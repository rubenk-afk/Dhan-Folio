
package com.pennypilot.service;

import com.pennypilot.dto.CreateRefundRequest;
import com.pennypilot.dto.RefundResponse;

import com.pennypilot.entity.Account;
import com.pennypilot.entity.AccountType;
import com.pennypilot.entity.Refund;
import com.pennypilot.entity.Transaction;
import com.pennypilot.entity.TransactionType;

import com.pennypilot.repository.RefundRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@Service
public class RefundService {

    private final RefundRepository refundRepository;
    private final EntityManager entityManager;

    public RefundService(
            RefundRepository refundRepository,
            EntityManager entityManager) {

        this.refundRepository = refundRepository;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public List<RefundResponse> getRefunds(Long userId, Long transactionId) {
        Transaction transaction = entityManager.find(Transaction.class, transactionId);
        if (transaction == null || !transaction.getUser().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaction not found");
        }
        return refundRepository.findByUser_IdAndOriginalTransaction_IdOrderByCreatedAtDescIdDesc(userId, transactionId)
                .stream()
                .map(refund -> new RefundResponse(refund.getId(), refund.getAmount(),
                        refund.getAmount().setScale(2).toPlainString(), refund.getNativeAmount(),
                        refund.getNativeAmount()==null?null:refund.getNativeAmount().setScale(2).toPlainString(),
                        refund.getReason(), refund.getCreatedAt()))
                .toList();
    }

    @Transactional
    public Long createRefund(
            Long userId,
            Long transactionId,
            CreateRefundRequest request) {

        // STEP 1: Validate refund amount
        BigDecimal amount = request.getAmount();

        if (amount == null ||
                amount.signum() <= 0 ||
                amount.scale() > 2 ||
                amount.precision() - amount.scale() > 17) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid refund amount"
            );
        }
        BigDecimal requestedNative=request.getNativeAmount();
        if(requestedNative!=null && (requestedNative.signum()<=0 || requestedNative.scale()>2 ||
                requestedNative.precision()-requestedNative.scale()>17))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid native refund amount");

        if (entityManager.find(com.pennypilot.entity.User.class, userId, LockModeType.PESSIMISTIC_WRITE) == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found");
        }
        String reason = request.getReason() == null ? null : request.getReason().trim();
        if (reason != null && reason.length() > 255) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason too long");
        String requestKey = request.getClientRequestId() == null ? null : request.getClientRequestId().toString();
        if (requestKey != null) {
            Refund existing = refundRepository.findByUser_IdAndClientRequestId(userId, requestKey).orElse(null);
            if (existing != null) {
                if (!existing.getOriginalTransaction().getId().equals(transactionId)
                        || existing.getAmount().compareTo(amount) != 0
                        || (existing.getNativeAmount()==null ? request.getNativeAmount()!=null :
                            request.getNativeAmount()==null || existing.getNativeAmount().compareTo(request.getNativeAmount())!=0)
                        || !java.util.Objects.equals(existing.getReason(), reason)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Request ID already used with different details");
                }
                return existing.getId();
            }
        }

        // STEP 2: Lock original transaction
        // This prevents concurrent over-refunding
        Transaction original = entityManager.find(
                Transaction.class,
                transactionId,
                LockModeType.PESSIMISTIC_WRITE
        );

        // STEP 3: Verify transaction ownership
        if (original == null ||
                !original.getUser().getId().equals(userId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Transaction not found"
            );
        }

        // STEP 4: Only expenses can be refunded
        if (original.getType() != TransactionType.EXPENSE) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only expenses can be refunded"
            );
        }
        boolean foreign=original.getNativeAmount()!=null;
        if(foreign != (request.getNativeAmount()!=null))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    foreign?"Enter the native refund amount and reviewed reporting value":"Native amount is only for foreign expenses");

        // STEP 5: Calculate previous refunds
        BigDecimal alreadyRefunded =
                refundRepository.getTotalRefunded(
                        transactionId,
                        userId
                );

        if (alreadyRefunded == null) {
            alreadyRefunded = BigDecimal.ZERO;
        }
        BigDecimal nativeReceived=request.getNativeAmount();
        if(foreign){
            BigDecimal nativeUsed=refundRepository.getTotalNativeRefunded(transactionId,userId);
            if(nativeUsed==null)nativeUsed=BigDecimal.ZERO;
            BigDecimal expected;
            try{expected=ForeignRefundMath.quote(original.getAmount(),original.getNativeAmount(),
                    alreadyRefunded,nativeUsed,nativeReceived);}
            catch(IllegalArgumentException invalid){throw new ResponseStatusException(HttpStatus.CONFLICT,invalid.getMessage());}
            if(amount.compareTo(expected)!=0)
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Reporting refund value changed; review again");
        }

        // STEP 6: Calculate remaining refundable amount
        BigDecimal refundableAmount =
                original.getAmount().subtract(alreadyRefunded);

        if (amount.compareTo(refundableAmount) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Refund exceeds remaining refundable amount"
            );
        }

        // STEP 7: Identify original payment account
        Account originalAccount = original.getSourceAccount();

        if (originalAccount == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Original payment account not found"
            );
        }

        // STEP 8: Lock account before changing balance
        Account account = entityManager.find(
                Account.class,
                originalAccount.getId(),
                LockModeType.PESSIMISTIC_WRITE
        );

        if (account == null ||
                !account.getUser().getId().equals(userId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Account not found"
            );
        }

        if (account.isArchived()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Restore the account before refunding"
            );
        }

        if (account.getType() == AccountType.CREDIT_CARD) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Credit card refunds are not supported yet"
            );
        }
        if(foreign && !original.getNativeCurrency().equals(account.getCurrency()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Original account currency changed");

        BigDecimal cashAmount=foreign?nativeReceived:amount;
        if (account.getBalance().add(cashAmount).compareTo(new BigDecimal("99999999999999999.99")) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Account balance limit exceeded");
        }
        // STEP 9: Credit money back to the account
        account.setBalance(
                account.getBalance().add(cashAmount)
        );

        // STEP 10: Create refund record
        Refund refund = new Refund();

        refund.setUser(original.getUser());
        refund.setOriginalTransaction(original);
        refund.setAccount(account);
        refund.setAmount(amount);
        refund.setNativeAmount(nativeReceived);
        refund.setClientRequestId(requestKey);



        refund.setReason(
                reason == null ? null : reason.trim()
        );

        // STEP 11: Save refund
        Refund saved = refundRepository.save(refund);

        return saved.getId();
    }
}
