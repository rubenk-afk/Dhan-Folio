
package com.pennypilot.service;

import com.pennypilot.dto.CreateTransactionRequest;
import com.pennypilot.dto.TransactionResponse;

import com.pennypilot.entity.Account;
import com.pennypilot.entity.AccountType;
import com.pennypilot.entity.Category;
import com.pennypilot.entity.Transaction;
import com.pennypilot.entity.TransactionType;
import com.pennypilot.entity.User;

import com.pennypilot.repository.CategoryRepository;
import com.pennypilot.repository.TransactionRepository;
import com.pennypilot.repository.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import com.pennypilot.dto.UpdateTransactionRequest;
import com.pennypilot.dto.UpdateTransactionCategoryRequest;

@Service
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final EntityManager entityManager;

    public TransactionService(
            TransactionRepository transactionRepository,
            UserRepository userRepository,
            EntityManager entityManager,
            CategoryRepository categoryRepository) {

        this.transactionRepository = transactionRepository;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.categoryRepository = categoryRepository;
    }

    // CREATE TRANSACTION
    @Transactional
    public Long createTransaction(
            Long userId,
            CreateTransactionRequest request) {
        return create(userId, request, "MANUAL");
    }

    @Transactional
    public Long recordUpiTransaction(Long userId, CreateTransactionRequest request) {
        return create(userId, request, "UPI");
    }

    private Long create(Long userId, CreateTransactionRequest request, String paymentSource) {
        User user = entityManager.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found");

        BigDecimal amount = request.getAmount();

        if (request.getType() == null ||
                amount == null ||
                amount.signum() <= 0 ||
                amount.scale() > 2 ||
                amount.precision() - amount.scale() > 17) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid transaction type or amount"
            );
        }

        String description = request.getDescription() == null ? null : request.getDescription().trim();
        if (description != null && description.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Description too long");
        }
        var occurredAt = validatedDate(request.getOccurredAt());
        String merchant = optionalText(request.getMerchant(), 120);
        String note = optionalText(request.getNote(), 500);
        String requestKey = request.getClientRequestId() == null ? null : request.getClientRequestId().toString();
        String fingerprint = com.pennypilot.util.RequestFingerprint.of(request.getType(), amount.setScale(2),
                description, request.getSourceAccountId(), request.getDestinationAccountId(), request.getCategoryId());
        if(request.getNativeAmount()!=null || request.getLedgerPerNative()!=null || request.getConversionDate()!=null)
            fingerprint=com.pennypilot.util.RequestFingerprint.of(fingerprint,request.getNativeAmount(),
                    request.getLedgerPerNative(),request.getConversionDate());
        // Preserve idempotency for request IDs created before metadata was supported.
        if (occurredAt != null || merchant != null || note != null) {
            fingerprint = com.pennypilot.util.RequestFingerprint.of(fingerprint, occurredAt, merchant, note);
        }
        if (requestKey != null) {
            Transaction existing = transactionRepository.findByUser_IdAndClientRequestId(userId, requestKey).orElse(null);
            if (existing != null) {
                if (!java.util.Objects.equals(existing.getRequestFingerprint(), fingerprint)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Request ID already used with different details");
                }
                return existing.getId();
            }
        }

        // CATEGORY VALIDATION
        Category category = null;
        Long categoryId = request.getCategoryId();

        if (request.getType() == TransactionType.TRANSFER
                && categoryId != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Transfers cannot have categories"
            );
        }

        if (categoryId != null) {

            category = categoryRepository
                    .findByIdAndUser_Id(categoryId, userId)
                    .orElseThrow(() ->
                            new ResponseStatusException(
                                    HttpStatus.NOT_FOUND,
                                    "Category not found"
                            )
                    );

            if (category.isArchived()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Archived categories cannot be used"
                );
            }

            if (category.getType() != request.getType()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Category type does not match transaction type"
                );
            }
        }

        // ACCOUNT VALIDATION
        Account source = null;
        Account destination = null;
        BigDecimal accountAmount=amount;
        String nativeCurrency=null;

        Long sourceId = request.getSourceAccountId();
        Long destinationId = request.getDestinationAccountId();

        switch (request.getType()) {

            case INCOME -> {

                if (destinationId == null || sourceId != null) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Income requires only a destination account"
                    );
                }

                destination = lockAccount(destinationId, userId, true);
                accountAmount=accountAmount(request,destination,user,paymentSource,occurredAt,amount);
                if(request.getNativeAmount()!=null)nativeCurrency=destination.getCurrency();

                destination.setBalance(
                        checkedBalance(destination.getBalance().add(accountAmount))
                );
            }

            case EXPENSE -> {

                if (sourceId == null || destinationId != null) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Expense requires only a source account"
                    );
                }

                source = lockAccount(sourceId, userId, true);
                accountAmount=accountAmount(request,source,user,paymentSource,occurredAt,amount);
                if(request.getNativeAmount()!=null)nativeCurrency=source.getCurrency();

                deductBalance(source, accountAmount);
            }

            case TRANSFER -> {
                if(request.getNativeAmount()!=null || request.getLedgerPerNative()!=null || request.getConversionDate()!=null)
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Use the explicit currency transfer workflow");

                if (sourceId == null ||
                        destinationId == null ||
                        sourceId.equals(destinationId)) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Transfer requires two different accounts"
                    );
                }

                // Lock both accounts in consistent ID order
                Account first = lockAccount(
                        Math.min(sourceId, destinationId),
                        userId
                );

                Account second = lockAccount(
                        Math.max(sourceId, destinationId),
                        userId
                );

                if (sourceId < destinationId) {
                    source = first;
                    destination = second;
                } else {
                    source = second;
                    destination = first;
                }

                deductBalance(source, amount);

                destination.setBalance(
                        checkedBalance(destination.getBalance().add(amount))
                );
            }
        }

        // SAVE TRANSACTION
        Transaction transaction = new Transaction();

        transaction.setUser(user);
        transaction.setClientRequestId(requestKey);
        transaction.setRequestFingerprint(requestKey == null ? null : fingerprint);
        transaction.setType(request.getType());
        transaction.setAmount(amount);
        if(nativeCurrency!=null){
            transaction.setNativeAmount(accountAmount);
            transaction.setNativeCurrency(nativeCurrency);
            transaction.setLedgerPerNative(request.getLedgerPerNative());
            transaction.setConversionDate(request.getConversionDate());
        }

        transaction.setDescription(
                request.getDescription() == null
                        ? null
                        : request.getDescription().trim()
        );

        transaction.setSourceAccount(source);
        transaction.setDestinationAccount(destination);
        transaction.setCategory(category);
        if (occurredAt != null) transaction.setOccurredAt(occurredAt);
        transaction.setMerchant(merchant);
        transaction.setNote(note);
        transaction.setPaymentSource(paymentSource);

        Transaction saved =
                transactionRepository.save(transaction);

        return saved.getId();
    }

    // GET USER TRANSACTION HISTORY
    @Transactional(readOnly = true)
    public List<TransactionResponse> getUserTransactions(
            Long userId) {

        List<Transaction> transactions =
                transactionRepository
                        .findByUser_IdOrderByOccurredAtDescIdDesc(userId);

        return transactions.stream().map(this::toResponse).toList();
    }

    // LOCK AND VALIDATE ACCOUNT
    private Account lockAccount(
            Long accountId,
            Long userId) {
        return lockAccount(accountId,userId,false);
    }

    private Account lockAccount(
            Long accountId,
            Long userId, boolean allowForeign) {

        Account account = entityManager.find(
                Account.class,
                accountId,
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
                    "Archived accounts cannot be used"
            );
        }

        if (account.getType() == AccountType.CREDIT_CARD) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Credit card transactions are not supported yet"
            );
        }

        if (!allowForeign && !account.getCurrency().equals(account.getUser().getLedgerCurrency())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Use the explicit currency transfer workflow for non-ledger-currency accounts");
        }

        return account;
    }

    private BigDecimal accountAmount(CreateTransactionRequest request,Account account,User user,
                                     String paymentSource,java.time.Instant occurredAt,BigDecimal ledgerAmount){
        boolean foreign=!account.getCurrency().equals(user.getLedgerCurrency());
        BigDecimal nativeAmount=request.getNativeAmount(),rate=request.getLedgerPerNative();
        LocalDate rateDate=request.getConversionDate();
        if(!foreign){
            if(nativeAmount!=null || rate!=null || rateDate!=null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Conversion details require a foreign-currency account");
            return ledgerAmount;
        }
        if(nativeAmount==null && rate==null && rateDate==null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Foreign-currency account needs an explicit native amount and conversion snapshot");
        if(!"MANUAL".equals(paymentSource) || request.getClientRequestId()==null || nativeAmount==null ||
                nativeAmount.signum()<=0 || nativeAmount.scale()<0 || nativeAmount.scale()>2 ||
                nativeAmount.precision()-nativeAmount.scale()>17 || rate==null || rate.signum()<=0 ||
                rate.scale()<0 || rate.scale()>12 || rate.precision()-rate.scale()>12 || rateDate==null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Foreign income and expense need an exact native amount, dated manual rate and request ID");
        LocalDate transactionDate=(occurredAt==null?java.time.Instant.now():occurredAt)
                .atZone(ZoneId.of("Asia/Kolkata")).toLocalDate();
        if(rateDate.isAfter(transactionDate) || rateDate.isBefore(LocalDate.of(1900,1,1)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Rate date must be on or before the transaction date");
        BigDecimal converted=nativeAmount.multiply(rate).setScale(2,RoundingMode.HALF_UP);
        if(converted.compareTo(ledgerAmount)!=0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Ledger amount must equal native amount multiplied by the manual rate, rounded to two decimals");
        return nativeAmount;
    }

    private BigDecimal checkedBalance(BigDecimal value) {
        if (value.compareTo(new BigDecimal("99999999999999999.99")) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Account balance limit exceeded");
        }
        return value;
    }

    // DEDUCT MONEY SAFELY
    private void deductBalance(
            Account account,
            BigDecimal amount) {

        if (account.getBalance().compareTo(amount) < 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Insufficient account balance"
            );
        }

        account.setBalance(
                account.getBalance().subtract(amount)
        );
    }

    @Transactional(readOnly = true)
    public TransactionResponse getTransactionById(
            Long userId,
            Long transactionId) {

        // STEP 1: Find transaction belonging to user
        Transaction transaction = transactionRepository
                .findByIdAndUser_Id(transactionId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Transaction not found"
                        )
                );

        return toResponse(transaction);
    }

    private TransactionResponse toResponse(Transaction transaction) {
        return new TransactionResponse(
                transaction.getId(), transaction.getRevision(),
                transaction.getType(),
                transaction.getAmount(),
                transaction.getNativeAmount(),transaction.getNativeCurrency(),
                transaction.getLedgerPerNative(),transaction.getConversionDate(),
                transaction.getDescription(),

                transaction.getSourceAccount() == null
                        ? null
                        : transaction.getSourceAccount().getId(),

                transaction.getDestinationAccount() == null
                        ? null
                        : transaction.getDestinationAccount().getId(),

                transaction.getCreatedAt(),

                transaction.getCategory() == null
                        ? null
                        : transaction.getCategory().getId(),
                transaction.getOccurredAt(), transaction.getMerchant(), transaction.getNote(), transaction.getPaymentSource()
        );
    }

    @Transactional
    public void updateTransaction(
            Long userId,
            Long transactionId,
            UpdateTransactionRequest request) {

        User user=entityManager.find(User.class,userId,LockModeType.PESSIMISTIC_WRITE);
        if(user==null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"User not found");
        Transaction transaction=entityManager.find(Transaction.class,transactionId,LockModeType.PESSIMISTIC_WRITE);
        if(transaction==null || !transaction.getUser().getId().equals(userId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Transaction not found");
        if(transaction.getDeletedAt()!=null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Restore the transaction before editing");
        if(request.getExpectedRevision()==null || request.getExpectedRevision()!=transaction.getRevision())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Transaction changed; refresh before editing");
        if(request.getOccurredAt()!=null && hasFinancialLinks(transactionId) &&
                !validatedDate(request.getOccurredAt()).equals(transaction.getOccurredAt()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Linked transaction date cannot be changed");

        // STEP 2: Validate description
        String description = request.getDescription();

        if (description == null ||
                description.isBlank() ||
                description.length() > 255) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Description must be between 1 and 255 characters"
            );
        }

        // STEP 3: Update description
        transaction.setDescription(description.trim());
        if (request.getOccurredAt() != null) transaction.setOccurredAt(validatedDate(request.getOccurredAt()));
        if (request.getMerchant() != null) transaction.setMerchant(optionalText(request.getMerchant(), 120));
        if (request.getNote() != null) transaction.setNote(optionalText(request.getNote(), 500));
    }

    @Transactional(readOnly = true)
    public List<com.pennypilot.dto.TrashedTransactionResponse> getTrash(Long userId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows=entityManager.createNativeQuery("""
                SELECT id,description,type,amount,native_amount,native_currency,deleted_at,revision,
                       source_account_id,destination_account_id,payment_source FROM transactions
                WHERE user_id=:owner AND deleted_at IS NOT NULL
                  AND deleted_at >= :cutoff ORDER BY deleted_at DESC,id DESC
                """).setParameter("owner",userId)
                .setParameter("cutoff",java.time.Instant.now().minus(java.time.Duration.ofDays(30)))
                .getResultList();
        return rows.stream().map(row->new com.pennypilot.dto.TrashedTransactionResponse(
                ((Number)row[0]).longValue(),(String)row[1],row[2].toString(),
                (BigDecimal)row[3],(BigDecimal)row[4],(String)row[5],
                ((BigDecimal)row[3]).setScale(2).toPlainString(),
                row[4]==null?null:((BigDecimal)row[4]).setScale(2).toPlainString(),
                ((java.time.LocalDateTime)row[6]).toInstant(java.time.ZoneOffset.UTC),
                ((Number)row[7]).longValue(),row[8]==null?null:((Number)row[8]).longValue(),
                row[9]==null?null:((Number)row[9]).longValue(),(String)row[10])).toList();
    }

    @Transactional
    public void trash(Long userId,Long id,com.pennypilot.dto.TransactionMutationRequest request) {
        lockUserForMutation(userId);
        Transaction txn=lockedTransaction(userId,id);
        String key=request.clientOperationId().toString();
        if(txn.getDeletedAt()!=null) {
            if(key.equals(txn.getLastDeleteKey()))return;
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Transaction is already in trash");
        }
        if(txn.getRevision()!=request.expectedRevision())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Transaction changed; refresh before moving it to trash");
        if(!"MANUAL".equals(txn.getPaymentSource())||hasFinancialLinks(id))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Linked transaction cannot be moved to trash");
        adjustBalances(userId,txn,true);
        txn.setDeletedAt(java.time.Instant.now());txn.setLastDeleteKey(key);
    }

    @Transactional
    public void restore(Long userId,Long id,com.pennypilot.dto.TransactionMutationRequest request) {
        lockUserForMutation(userId);
        Transaction txn=lockedTransaction(userId,id);
        String key=request.clientOperationId().toString();
        if(txn.getDeletedAt()==null) {
            if(key.equals(txn.getLastRestoreKey()))return;
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Transaction is not in trash");
        }
        if(txn.getDeletedAt().isBefore(java.time.Instant.now().minus(java.time.Duration.ofDays(30))))
            throw new ResponseStatusException(HttpStatus.GONE,"Trash retention has expired");
        if(txn.getRevision()!=request.expectedRevision())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Trash entry changed; refresh before restoring");
        adjustBalances(userId,txn,false);
        entityManager.flush();
        int updated=entityManager.createNativeQuery("""
                UPDATE transactions SET deleted_at=NULL,last_restore_key=:key,revision=revision+1
                WHERE id=:id AND user_id=:owner AND deleted_at IS NOT NULL AND revision=:revision
                """).setParameter("key",key).setParameter("id",id).setParameter("owner",userId)
                .setParameter("revision",request.expectedRevision()).executeUpdate();
        if(updated!=1)throw new ResponseStatusException(HttpStatus.CONFLICT,"Trash entry changed during restore");
        entityManager.detach(txn);
    }

    @org.springframework.scheduling.annotation.Scheduled(cron="0 0 3 * * *",zone="UTC")
    @Transactional
    public void purgeExpiredTrash() {
        entityManager.createNativeQuery("DELETE FROM transactions WHERE deleted_at < :cutoff")
                .setParameter("cutoff",java.time.Instant.now().minus(java.time.Duration.ofDays(30)))
                .executeUpdate();
    }

    private void lockUserForMutation(Long userId) {
        if(entityManager.find(User.class,userId,LockModeType.PESSIMISTIC_WRITE)==null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"User not found");
    }
    private Transaction lockedTransaction(Long userId,Long id) {
        @SuppressWarnings("unchecked")
        List<Transaction> rows=entityManager.createNativeQuery(
                "SELECT * FROM transactions WHERE id=:id AND user_id=:owner FOR UPDATE",Transaction.class)
                .setParameter("id",id).setParameter("owner",userId).getResultList();
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Transaction not found");
        return rows.getFirst();
    }
    private void adjustBalances(Long userId,Transaction txn,boolean reverse) {
        java.util.Map<Long,BigDecimal> changes=new java.util.HashMap<>();
        BigDecimal direction=reverse?BigDecimal.ONE:BigDecimal.ONE.negate();
        if(txn.getSourceAccount()!=null)changes.merge(txn.getSourceAccount().getId(),
                txn.getAccountAmount().multiply(direction),BigDecimal::add);
        if(txn.getDestinationAccount()!=null)changes.merge(txn.getDestinationAccount().getId(),
                txn.getAccountAmount().multiply(direction.negate()),BigDecimal::add);
        for(Long id:changes.keySet().stream().sorted().toList()) {
            Account account=lockAccount(id,userId,txn.getNativeAmount()!=null);
            BigDecimal balance=checkedBalance(account.getBalance().add(changes.get(id)));
            if(balance.signum()<0)throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Account balance would be negative");
            account.setBalance(balance);
        }
    }

    @Transactional
    public void updateFinancial(Long userId, Long transactionId,
            com.pennypilot.dto.UpdateFinancialTransactionRequest request) {
        if(request.expectedRevision()==null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Expected transaction revision is required");
        User user=entityManager.find(User.class,userId,LockModeType.PESSIMISTIC_WRITE);
        if(user==null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"User not found");
        Transaction txn=entityManager.find(Transaction.class,transactionId,LockModeType.PESSIMISTIC_WRITE);
        if(txn==null || !txn.getUser().getId().equals(userId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Transaction not found");
        String key=request.clientOperationId()==null?null:request.clientOperationId().toString();
        String fingerprint=key==null?null:com.pennypilot.util.RequestFingerprint.of(
                request.expectedRevision(),request.amount(),request.sourceAccountId(),
                request.destinationAccountId(),request.description(),request.occurredAt(),
                request.merchant(),request.note());
        if(key!=null && key.equals(txn.getLastEditKey())) {
            if(fingerprint.equals(txn.getLastEditFingerprint()) &&
                    txn.getRevision()==request.expectedRevision()+1) return;
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Operation was replayed after this transaction changed");
        }
        if(request.expectedRevision()!=txn.getRevision())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Transaction changed; refresh before editing");
        if(!"MANUAL".equals(txn.getPaymentSource()) || hasFinancialLinks(transactionId))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Linked transaction cannot change amount or accounts");
        if(txn.getNativeAmount()!=null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Foreign entries need a dedicated conversion correction; use reviewed trash and a new entry");
        BigDecimal amount=request.amount();
        if(amount==null || amount.signum()<=0 || amount.scale()>2 || amount.precision()-amount.scale()>17)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid amount");
        String description=request.description()==null?null:request.description().trim();
        if(description==null || description.isEmpty() || description.length()>255)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Description must be between 1 and 255 characters");
        Long source=request.sourceAccountId(),destination=request.destinationAccountId();
        switch(txn.getType()) {
            case EXPENSE -> { if(source==null || destination!=null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Expense needs one source account"); }
            case INCOME -> { if(destination==null || source!=null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Income needs one destination account"); }
            case TRANSFER -> { if(source==null || destination==null || source.equals(destination)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Transfer needs two different accounts"); }
        }
        Long oldSource=txn.getSourceAccount()==null?null:txn.getSourceAccount().getId();
        Long oldDestination=txn.getDestinationAccount()==null?null:txn.getDestinationAccount().getId();
        java.util.Map<Long,BigDecimal> changes=new java.util.HashMap<>();
        if(oldSource!=null) changes.merge(oldSource,txn.getAmount(),BigDecimal::add);
        if(oldDestination!=null) changes.merge(oldDestination,txn.getAmount().negate(),BigDecimal::add);
        if(source!=null) changes.merge(source,amount.negate(),BigDecimal::add);
        if(destination!=null) changes.merge(destination,amount,BigDecimal::add);
        java.util.Map<Long,Account> locked=new java.util.HashMap<>();
        for(Long id:changes.keySet().stream().sorted().toList()) locked.put(id,lockAccount(id,userId));
        for(var entry:changes.entrySet()) {
            Account account=locked.get(entry.getKey());
            BigDecimal balance=checkedBalance(account.getBalance().add(entry.getValue()));
            if(balance.signum()<0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Account balance would be negative");
            account.setBalance(balance);
        }
        txn.setSourceAccount(source==null?null:locked.get(source));
        txn.setDestinationAccount(destination==null?null:locked.get(destination));
        txn.setAmount(amount);
        txn.setDescription(description);
        if(request.occurredAt()!=null)txn.setOccurredAt(validatedDate(request.occurredAt()));
        txn.setMerchant(optionalText(request.merchant(),120));
        txn.setNote(optionalText(request.note(),500));
        if(key!=null) { txn.setLastEditKey(key);txn.setLastEditFingerprint(fingerprint); }
    }

    @Transactional
    public void updateForeignFinancial(Long userId,Long transactionId,
            com.pennypilot.dto.UpdateForeignFinancialTransactionRequest request) {
        if(request==null || request.expectedRevision()==null || request.expectedRevision()<0 ||
                request.accountId()==null || request.accountId()<=0 || request.clientOperationId()==null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Review a foreign entry with a revision and request ID");
        User user=entityManager.find(User.class,userId,LockModeType.PESSIMISTIC_WRITE);
        if(user==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"User not found");
        Transaction txn=entityManager.find(Transaction.class,transactionId,LockModeType.PESSIMISTIC_WRITE);
        if(txn==null || !txn.getUser().getId().equals(userId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Transaction not found");
        String key=request.clientOperationId().toString();
        String fingerprint=com.pennypilot.util.RequestFingerprint.of("FOREIGN",request.expectedRevision(),
                request.accountId(),request.nativeAmount(),request.amount(),request.ledgerPerNative(),request.conversionDate());
        if(key.equals(txn.getLastEditKey())){
            if(fingerprint.equals(txn.getLastEditFingerprint()) && txn.getRevision()==request.expectedRevision()+1)return;
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Foreign correction replay differs or entry changed");
        }
        if(txn.getRevision()!=request.expectedRevision())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Transaction changed; refresh before correcting");
        if(txn.getDeletedAt()!=null || !"MANUAL".equals(txn.getPaymentSource()) ||
                txn.getNativeAmount()==null || txn.getNativeCurrency()==null ||
                (txn.getType()!=TransactionType.EXPENSE && txn.getType()!=TransactionType.INCOME) ||
                hasFinancialLinks(transactionId))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Only active unlinked manual foreign entries can be corrected");
        Long oldAccountId=txn.getType()==TransactionType.EXPENSE?txn.getSourceAccount().getId():
                txn.getDestinationAccount().getId();
        java.util.Map<Long,Account> accounts=new java.util.HashMap<>();
        for(Long id:java.util.stream.Stream.of(oldAccountId,request.accountId()).distinct().sorted().toList())
            accounts.put(id,lockAccount(id,userId,true));
        Account oldAccount=accounts.get(oldAccountId),newAccount=accounts.get(request.accountId());
        if(!txn.getNativeCurrency().equals(oldAccount.getCurrency()) ||
                !txn.getNativeCurrency().equals(newAccount.getCurrency()) ||
                txn.getNativeCurrency().equals(user.getLedgerCurrency()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Choose a foreign account in the original native currency");
        for(Long id:accounts.keySet()){
            Number reconciliations=(Number)entityManager.createNativeQuery(
                    "SELECT COUNT(*) FROM account_reconciliations WHERE account_id=:id")
                    .setParameter("id",id).getSingleResult();
            if(reconciliations.longValue()!=0)
                throw new ResponseStatusException(HttpStatus.CONFLICT,"A reconciled account cannot use this financial correction");
        }
        if(request.amount()==null || request.amount().signum()<=0 || request.amount().scale()>2 ||
                request.amount().precision()-request.amount().scale()>17)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid reporting amount");
        CreateTransactionRequest conversion=new CreateTransactionRequest();
        conversion.setNativeAmount(request.nativeAmount());conversion.setLedgerPerNative(request.ledgerPerNative());
        conversion.setConversionDate(request.conversionDate());conversion.setClientRequestId(request.clientOperationId());
        BigDecimal nativeAmount=accountAmount(conversion,newAccount,user,"MANUAL",txn.getOccurredAt(),request.amount());
        java.util.Map<Long,BigDecimal> changes=new java.util.HashMap<>();
        BigDecimal direction=txn.getType()==TransactionType.EXPENSE?BigDecimal.ONE:BigDecimal.ONE.negate();
        changes.merge(oldAccountId,txn.getNativeAmount().multiply(direction),BigDecimal::add);
        changes.merge(request.accountId(),nativeAmount.multiply(direction.negate()),BigDecimal::add);
        for(var change:changes.entrySet()){
            Account account=accounts.get(change.getKey());
            BigDecimal balance=checkedBalance(account.getBalance().add(change.getValue()));
            if(balance.signum()<0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Account balance would be negative");
            account.setBalance(balance);
        }
        if(txn.getType()==TransactionType.EXPENSE)txn.setSourceAccount(newAccount);
        else txn.setDestinationAccount(newAccount);
        txn.setNativeAmount(nativeAmount);txn.setAmount(request.amount());
        txn.setLedgerPerNative(request.ledgerPerNative());txn.setConversionDate(request.conversionDate());
        txn.setLastEditKey(key);txn.setLastEditFingerprint(fingerprint);
    }

    private boolean hasFinancialLinks(Long id) {
        for(String sql:List.of(
                "SELECT COUNT(*) FROM refunds WHERE original_transaction_id = :id",
                "SELECT COUNT(*) FROM shared_expenses WHERE source_transaction_id = :id",
                "SELECT COUNT(*) FROM upi_captures WHERE linked_transaction_id = :id",
                "SELECT COUNT(*) FROM group_settlements WHERE linked_transaction_id = :id",
                "SELECT COUNT(*) FROM statement_posted_rows WHERE transaction_id = :id",
                "SELECT COUNT(*) FROM statement_relinks WHERE previous_transaction_id = :id OR transaction_id = :id",
                "SELECT COUNT(*) FROM recurring_occurrences WHERE transaction_id = :id")) {
            Number count=(Number)entityManager.createNativeQuery(sql).setParameter("id",id).getSingleResult();
            if(count.longValue()>0)return true;
        }
        return false;
    }

    private java.time.Instant validatedDate(java.time.Instant date) {
        if (date != null && (date.isBefore(java.time.Instant.parse("1900-01-01T00:00:00Z")) ||
                date.isAfter(java.time.Instant.now().plusSeconds(600)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a transaction date and time in the past");
        }
        return date == null ? null : date.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private String optionalText(String text, int length) {
        if (text == null || text.isBlank()) return null;
        String trimmed = text.trim();
        if (trimmed.length() > length) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Transaction text is too long");
        return trimmed;
    }

    @Transactional
    public void updateTransactionCategory(Long userId, Long transactionId,
            UpdateTransactionCategoryRequest request) {
        Transaction transaction=categoryCorrectionTarget(userId,transactionId,request.getExpectedRevision());
        Category category=categoryRepository.findByIdAndUser_Id(request.getCategoryId(),userId)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Category not found"));
        if(category.isArchived())throw new ResponseStatusException(HttpStatus.CONFLICT,"Archived category cannot be used");
        if(category.getType()!=transaction.getType())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Category type does not match transaction type");
        transaction.setCategory(category);
    }

    @Transactional
    public void removeTransactionCategory(Long userId,Long transactionId,Long expectedRevision) {
        Transaction transaction=categoryCorrectionTarget(userId,transactionId,expectedRevision);
        transaction.setCategory(null);
    }

    private Transaction categoryCorrectionTarget(Long userId,Long transactionId,Long expectedRevision) {
        lockUserForMutation(userId);
        Transaction transaction=lockedTransaction(userId,transactionId);
        if(transaction.getDeletedAt()!=null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Restore the transaction before changing its category");
        if(expectedRevision==null || expectedRevision!=transaction.getRevision())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Transaction changed; refresh before changing its category");
        if(transaction.getType()==TransactionType.TRANSFER)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Transfers cannot have categories");
        return transaction;
    }
}
