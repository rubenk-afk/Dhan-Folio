
package com.pennypilot.service;

import com.pennypilot.dto.CreateGroupSettlementRequest;
import com.pennypilot.dto.CreateMatchedGroupSettlementRequest;
import com.pennypilot.dto.GroupBalanceResponse;
import com.pennypilot.dto.GroupSettlementResponse;
import com.pennypilot.dto.MatchGroupSettlementRequest;
import com.pennypilot.dto.AllocateGroupCashRequest;

import com.pennypilot.entity.ExpenseGroup;
import com.pennypilot.entity.Friend;
import com.pennypilot.entity.GroupSettlement;
import com.pennypilot.entity.Transaction;
import com.pennypilot.entity.TransactionType;
import com.pennypilot.entity.User;

import com.pennypilot.repository.FriendRepository;
import com.pennypilot.repository.GroupSettlementRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;

@Service
public class GroupSettlementService {

    private final GroupSettlementRepository settlementRepository;
    private final FriendRepository friendRepository;
    private final GroupBalanceService balanceService;
    private final EntityManager entityManager;

    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    public GroupSettlementService(
            GroupSettlementRepository settlementRepository,
            FriendRepository friendRepository,
            GroupBalanceService balanceService,
            EntityManager entityManager) {

        this.settlementRepository = settlementRepository;
        this.friendRepository = friendRepository;
        this.balanceService = balanceService;
        this.entityManager = entityManager;
    }

    // ==========================================
    // 1. CREATE SETTLEMENT
    // ==========================================

    @Transactional
    public GroupSettlementResponse createSettlement(
            Long userId,
            Long groupId,
            CreateGroupSettlementRequest request) {

        // Lock the group to serialize settlement requests.
        ExpenseGroup group = findOwnedGroup(
                userId, groupId, true
        );

        UUID requestId = request.clientRequestId();

        if (requestId == null) {
            throw badRequest("Client request ID is required");
        }

        BigDecimal amount = validateAmount(request.amount());

        Long fromId = request.fromFriendId();
        Long toId = request.toFriendId();

        // Null friend ID means the group owner.
        if (Objects.equals(fromId, toId)) {
            throw badRequest(
                    "Sender and receiver must be different"
            );
        }

        String note = normalizeNote(request.note());

        // ======================================
        // 2. IDEMPOTENCY CHECK
        // ======================================

        GroupSettlement existing = settlementRepository
                .findByExpenseGroup_IdAndOwner_IdAndClientRequestId(
                        groupId,
                        userId,
                        requestId.toString()
                )
                .orElse(null);

        if (existing != null) {

            if (existing.isVoided()) {
                throw conflict(
                        "Request ID belongs to a voided settlement"
                );
            }

            boolean sameRequest =
                    Objects.equals(
                            friendId(existing.getFromFriend()),
                            fromId
                    )
                            && Objects.equals(
                            friendId(existing.getToFriend()),
                            toId
                    )
                            && existing.getAmount()
                            .compareTo(amount) == 0
                            && Objects.equals(
                            existing.getNote(),
                            note
                    )
                            && (
                            request.settledAt() == null
                                    || Objects.equals(
                                    existing.getSettledAt(),
                                    request.settledAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS)
                            )
                    );

            if (!sameRequest) {
                throw conflict(
                        "Request ID already used with different details"
                );
            }

            return toResponse(existing);
        }

        // ======================================
        // 3. VALIDATE PARTICIPANTS
        // ======================================

        Friend sender = findOwnedFriend(userId, fromId);
        Friend receiver = findOwnedFriend(userId, toId);

        String senderKey = participantKey(fromId);
        String receiverKey = participantKey(toId);

        // ======================================
        // 4. CHECK OUTSTANDING BALANCES
        // ======================================

        GroupBalanceResponse groupBalance =
                balanceService.getGroupBalances(
                        userId,
                        groupId
                );

        BigDecimal senderBalance = findNetBalance(
                groupBalance,
                senderKey
        );

        BigDecimal receiverBalance = findNetBalance(
                groupBalance,
                receiverKey
        );

        if (senderBalance.signum() >= 0) {
            throw conflict(
                    "Sender has no outstanding debt"
            );
        }

        if (receiverBalance.signum() <= 0) {
            throw conflict(
                    "Receiver is not owed money"
            );
        }

        BigDecimal maximumPayment =
                senderBalance.negate().min(receiverBalance);

        if (amount.compareTo(maximumPayment) > 0) {
            throw conflict(
                    "Settlement exceeds outstanding balance"
            );
        }

        // ======================================
        // 5. VALIDATE SETTLEMENT DATE
        // ======================================

        Instant now = Instant.now();

        Instant settledAt = request.settledAt();

        if (settledAt == null) {
            settledAt = now;
        }

        if (settledAt.isAfter(now)) {
            throw badRequest(
                    "Settlement date cannot be in the future"
            );
        }

        // ======================================
        // 6. SAVE SETTLEMENT
        // ======================================

        GroupSettlement settlement = new GroupSettlement();

        settlement.setExpenseGroup(group);
        settlement.setOwner(group.getOwner());

        settlement.setFromFriend(sender);
        settlement.setToFriend(receiver);

        settlement.setAmount(amount);
        settlement.setNote(note);

        settlement.setClientRequestId(
                requestId.toString()
        );

        settlement.setSettledAt(settledAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        settlement.setVoided(false);

        GroupSettlement saved =
                settlementRepository.saveAndFlush(settlement);

        // Recording a settlement updates the group ledger
        // through GroupBalanceService.
        // It does not initiate a bank or UPI transfer.

        return toResponse(saved);
    }

    // ==========================================
    // 7. GET ALL SETTLEMENTS
    // ==========================================

    /** Record an already completed partial repayment and classify its existing cash entry atomically. */
    @Transactional
    public GroupSettlementResponse createFromCashEntry(Long userId,Long groupId,
                                                        CreateMatchedGroupSettlementRequest request) {
        if(request==null || request.settlement()==null || request.cashEntry()==null)
            throw badRequest("Review the group repayment and cash entry");
        if(entityManager.find(User.class,userId,LockModeType.PESSIMISTIC_WRITE)==null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        GroupSettlementResponse recorded=createSettlement(userId,groupId,request.settlement());
        return matchCash(userId,groupId,recorded.id(),request.cashEntry());
    }

    // ==========================================
    // 7. GET ALL SETTLEMENTS
    // ==========================================

    @Transactional(readOnly = true)
    public List<GroupSettlementResponse> getSettlements(
            Long userId,
            Long groupId) {

        findOwnedGroup(userId, groupId, false);

        return settlementRepository
                .findByExpenseGroup_IdAndOwner_IdAndVoidedFalseOrderBySettledAtDesc(
                        groupId,
                        userId
                )
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // ==========================================
    // 8. GET ONE SETTLEMENT
    // ==========================================

    @Transactional(readOnly = true)
    public GroupSettlementResponse getSettlement(
            Long userId,
            Long groupId,
            Long settlementId) {

        findOwnedGroup(userId, groupId, false);

        GroupSettlement settlement =
                findOwnedSettlement(
                        userId,
                        groupId,
                        settlementId
                );

        return toResponse(settlement);
    }

    // ==========================================
    // 9. VOID SETTLEMENT
    // ==========================================

    @Transactional
    public void voidSettlement(
            Long userId,
            Long groupId,
            Long settlementId) {

        findOwnedGroup(userId, groupId, true);

        GroupSettlement settlement =
                findOwnedSettlement(
                        userId,
                        groupId,
                        settlementId
                );

        if(settlement.getLinkedTransaction()!=null)
            throw conflict("Unlink the reviewed cash entry before voiding this repayment");

        // Soft delete.
        // Preserve settlement history.
        settlement.setVoided(true);

        // GroupBalanceService excludes voided
        // settlements from outstanding balances.
        //
        // This does not reverse a real bank payment.
    }

    /** Classify one existing manual or confirmed UPI cash movement. Never posts a second movement. */
    @Transactional
    public GroupSettlementResponse matchCash(Long userId,Long groupId,Long settlementId,
                                             MatchGroupSettlementRequest request) {
        User user=entityManager.find(User.class,userId,LockModeType.PESSIMISTIC_WRITE);
        if(user==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        findOwnedGroup(userId,groupId,true);
        GroupSettlement settlement=findOwnedSettlement(userId,groupId,settlementId);
        if(request.transactionId()==null || request.expectedRevision()==null)throw badRequest("Choose a reviewed cash entry");
        Transaction transaction=entityManager.find(Transaction.class,request.transactionId(),LockModeType.PESSIMISTIC_WRITE);
        if(transaction==null || !transaction.getUser().getId().equals(userId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Cash entry not found");
        if(settlement.getLinkedTransaction()!=null) {
            if(settlement.getLinkedTransaction().getId().equals(transaction.getId()))return toResponse(settlement);
            throw conflict("Repayment is already matched to another cash entry");
        }
        if(transaction.getRevision()!=request.expectedRevision())throw conflict("Cash entry changed; review it again");
        TransactionType required=settlement.getToFriend()==null?TransactionType.INCOME:
                settlement.getFromFriend()==null?TransactionType.EXPENSE:null;
        if(required==null)throw conflict("A repayment between two friends cannot use your account entry");
        boolean upi="UPI".equals(transaction.getPaymentSource());
        if(transaction.getType()!=required || transaction.getAmount().compareTo(settlement.getAmount())!=0 ||
                transaction.getCategory()!=null || !(upi || "MANUAL".equals(transaction.getPaymentSource())) ||
                transaction.getNativeAmount()!=null || transaction.getDeletedAt()!=null)
            throw conflict("Choose an uncategorized reviewed cash entry of the same direction and exact amount");
        var account=required==TransactionType.INCOME?transaction.getDestinationAccount():transaction.getSourceAccount();
        if(account==null || !account.getUser().getId().equals(userId) ||
                !user.getLedgerCurrency().equals(account.getCurrency()))
            throw conflict("Choose an entry in your ledger currency");
        Number confirmed=(Number)entityManager.createNativeQuery("SELECT COUNT(*) FROM upi_captures " +
                        "WHERE user_id=:user AND linked_transaction_id=:id AND status='CONFIRMED'")
                .setParameter("user",userId).setParameter("id",transaction.getId()).getSingleResult();
        Number reviewCount=(Number)entityManager.createNativeQuery("SELECT COUNT(*) FROM upi_captures WHERE linked_transaction_id=:id")
                .setParameter("id",transaction.getId()).getSingleResult();
        if(upi && (confirmed.longValue()!=1 || reviewCount.longValue()!=1))
            throw conflict("UPI entry needs one matching confirmed review");
        if(!upi && reviewCount.longValue()!=0)throw conflict("Cash entry has a UPI review");
        for(String table:List.of("refunds WHERE original_transaction_id=:id",
                "shared_expenses WHERE source_transaction_id=:id",
                "recurring_occurrences WHERE transaction_id=:id",
                "group_settlements WHERE linked_transaction_id=:id")) {
            Number count=(Number)entityManager.createNativeQuery("SELECT COUNT(*) FROM "+table)
                    .setParameter("id",transaction.getId()).getSingleResult();
            if(count.longValue()>0)throw conflict("Cash entry is already linked to another financial record");
        }
        settlement.setLinkedTransaction(transaction);
        entityManager.flush();
        return toResponse(settlement);
    }

    /** Allocate one already recorded cash movement across reviewed settlements in this group.
     * User and transaction locks serialize allocations even when another group uses the same entry.
     */
    @Transactional
    public List<GroupSettlementResponse> allocateCash(Long userId, Long groupId, AllocateGroupCashRequest request) {
        if(request==null || request.transactionId()==null || request.expectedRevision()==null ||
                request.settlementIds()==null || request.settlementIds().size()<2 ||
                request.settlementIds().size()>100 ||
                new HashSet<>(request.settlementIds()).size()!=request.settlementIds().size())
            throw badRequest("Choose at least two distinct repayments to review");
        User user=entityManager.find(User.class,userId,LockModeType.PESSIMISTIC_WRITE);
        if(user==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        findOwnedGroup(userId,groupId,true);
        Transaction cash=entityManager.find(Transaction.class,request.transactionId(),LockModeType.PESSIMISTIC_WRITE);
        if(cash==null || !cash.getUser().getId().equals(userId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Cash entry not found");
        if(cash.getRevision()!=request.expectedRevision())throw conflict("Cash entry changed; review it again");
        if(cash.getDeletedAt()!=null || !"MANUAL".equals(cash.getPaymentSource()) || cash.getCategory()!=null ||
                (cash.getType()!=TransactionType.INCOME && cash.getType()!=TransactionType.EXPENSE) ||
                cash.getNativeAmount()!=null)
            throw conflict("Choose an active uncategorized manual ledger-currency entry");
        var account=cash.getType()==TransactionType.INCOME?cash.getDestinationAccount():cash.getSourceAccount();
        if(account==null || !account.getUser().getId().equals(userId) ||
                !user.getLedgerCurrency().equals(account.getCurrency()))
            throw conflict("Choose an entry in your ledger currency");
        for(String table:List.of("refunds WHERE original_transaction_id=:id",
                "shared_expenses WHERE source_transaction_id=:id",
                "upi_captures WHERE linked_transaction_id=:id",
                "recurring_occurrences WHERE transaction_id=:id")) {
            Number count=(Number)entityManager.createNativeQuery("SELECT COUNT(*) FROM "+table)
                    .setParameter("id",cash.getId()).getSingleResult();
            if(count.longValue()>0)throw conflict("Cash entry belongs to another financial record");
        }
        BigDecimal already=(BigDecimal)entityManager.createNativeQuery("SELECT COALESCE(SUM(amount),0) FROM group_settlements " +
                        "WHERE owner_id=:user AND linked_transaction_id=:cash AND voided=0")
                .setParameter("user",userId).setParameter("cash",cash.getId()).getSingleResult();
        Number wrongDirection=(Number)entityManager.createNativeQuery("SELECT COUNT(*) FROM group_settlements " +
                        "WHERE owner_id=:user AND linked_transaction_id=:cash AND voided=0 AND " +
                        (cash.getType()==TransactionType.INCOME?"to_friend_id IS NOT NULL":"from_friend_id IS NOT NULL"))
                .setParameter("user",userId).setParameter("cash",cash.getId()).getSingleResult();
        if(wrongDirection.longValue()>0)throw conflict("Cash entry is already allocated in the opposite direction");
        BigDecimal requested=BigDecimal.ZERO;
        List<GroupSettlement> selected=new java.util.ArrayList<>();
        for(Long id:request.settlementIds()) {
            GroupSettlement settlement=findOwnedSettlement(userId,groupId,id);
            if(settlement.getFromFriend()==null && cash.getType()!=TransactionType.EXPENSE ||
                    settlement.getToFriend()==null && cash.getType()!=TransactionType.INCOME ||
                    settlement.getFromFriend()!=null && settlement.getToFriend()!=null)
                throw conflict("Repayment direction does not match the cash entry");
            if(settlement.getLinkedTransaction()!=null) {
                if(!settlement.getLinkedTransaction().getId().equals(cash.getId()))
                    throw conflict("A repayment is already matched to another entry");
            } else requested=requested.add(settlement.getAmount());
            selected.add(settlement);
        }
        if(requested.signum()==0)return selected.stream().map(this::toResponse).toList();
        if(already.add(requested).compareTo(cash.getAmount())>0)
            throw conflict("Repayments exceed the remaining cash entry amount");
        for(GroupSettlement settlement:selected)settlement.setLinkedTransaction(cash);
        entityManager.flush();
        return selected.stream().map(this::toResponse).toList();
    }

    /** Exact owner-wide totals include archived groups, which the group list cannot expose. */
    @Transactional(readOnly = true)
    public Map<Long,String> cashAllocationTotals(Long userId, Long groupId) {
        findOwnedGroup(userId,groupId,false);
        Map<Long,String> totals=new LinkedHashMap<>();
        @SuppressWarnings("unchecked") List<Object[]> rows=entityManager.createNativeQuery(
                "SELECT linked_transaction_id,SUM(amount) FROM group_settlements " +
                "WHERE owner_id=:user AND voided=0 AND linked_transaction_id IS NOT NULL " +
                "GROUP BY linked_transaction_id ORDER BY linked_transaction_id")
                .setParameter("user",userId).getResultList();
        for(Object[] row:rows)totals.put(((Number)row[0]).longValue(),((BigDecimal)row[1]).toPlainString());
        return totals;
    }

    @Transactional
    public void unlinkCash(Long userId,Long groupId,Long settlementId) {
        User user=entityManager.find(User.class,userId,LockModeType.PESSIMISTIC_WRITE);
        if(user==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        findOwnedGroup(userId,groupId,true);
        GroupSettlement settlement=findOwnedSettlement(userId,groupId,settlementId);
        settlement.setLinkedTransaction(null);
    }

    // ==========================================
    // 10. GROUP OWNERSHIP VALIDATION
    // ==========================================

    private ExpenseGroup findOwnedGroup(
            Long userId,
            Long groupId,
            boolean lock) {

        ExpenseGroup group;

        if (lock) {
            group = entityManager.find(
                    ExpenseGroup.class,
                    groupId,
                    LockModeType.PESSIMISTIC_WRITE
            );
        } else {
            group = entityManager.find(
                    ExpenseGroup.class,
                    groupId
            );
        }

        if (group == null
                || group.isArchived()
                || !group.getOwner().getId().equals(userId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Group not found"
            );
        }

        return group;
    }

    // ==========================================
    // 11. FIND OWNED SETTLEMENT
    // ==========================================

    private GroupSettlement findOwnedSettlement(
            Long userId,
            Long groupId,
            Long settlementId) {

        return settlementRepository
                .findByIdAndExpenseGroup_IdAndOwner_IdAndVoidedFalse(
                        settlementId,
                        groupId,
                        userId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Settlement not found"
                        )
                );
    }

    // ==========================================
    // 12. FIND OWNED FRIEND
    // ==========================================

    private Friend findOwnedFriend(
            Long userId,
            Long friendId) {

        // Null means group owner.
        if (friendId == null) {
            return null;
        }

        Friend friend = friendRepository
                .findById(friendId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Friend not found"
                        )
                );

        if (!friend.getOwner().getId().equals(userId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Friend not found"
            );
        }

        // Archived friends can still settle
        // historical outstanding debts.
        return friend;
    }

    // ==========================================
    // 13. FIND PARTICIPANT BALANCE
    // ==========================================

    private BigDecimal findNetBalance(
            GroupBalanceResponse response,
            String key) {

        return response.balances()
                .stream()
                .filter(balance ->
                        balance.participantKey().equals(key)
                )
                .map(
                        GroupBalanceResponse
                                .ParticipantBalance::netBalance
                )
                .findFirst()
                .orElse(BigDecimal.ZERO);
    }

    // ==========================================
    // 14. PARTICIPANT HELPERS
    // ==========================================

    private String participantKey(Long friendId) {

        return friendId == null
                ? "OWNER"
                : "FRIEND:" + friendId;
    }

    private Long friendId(Friend friend) {

        return friend == null
                ? null
                : friend.getId();
    }

    // ==========================================
    // 15. VALIDATE AMOUNT
    // ==========================================

    private BigDecimal validateAmount(
            BigDecimal amount) {

        if (amount == null
                || amount.signum() <= 0
                || amount.scale() > 2
                || amount.precision() - amount.scale() > 17) {

            throw badRequest(
                    "Invalid settlement amount"
            );
        }

        return amount.setScale(
                2,
                RoundingMode.UNNECESSARY
        );
    }

    // ==========================================
    // 16. NORMALIZE NOTE
    // ==========================================

    private String normalizeNote(String note) {

        if (note == null) {
            return null;
        }

        String normalized = note.trim();

        if (normalized.length() > 255) {
            throw badRequest(
                    "Settlement note is too long"
            );
        }

        return normalized.isEmpty()
                ? null
                : normalized;
    }

    // ==========================================
    // 17. ERROR HELPERS
    // ==========================================

    private ResponseStatusException badRequest(
            String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    private ResponseStatusException conflict(
            String message) {

        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message
        );
    }

    // ==========================================
    // 18. RESPONSE MAPPER
    // ==========================================

    private GroupSettlementResponse toResponse(
            GroupSettlement settlement) {

        Friend sender = settlement.getFromFriend();
        Friend receiver = settlement.getToFriend();

        return new GroupSettlementResponse(
                settlement.getId(),
                settlement.getExpenseGroup().getId(),

                UUID.fromString(
                        settlement.getClientRequestId()
                ),

                friendId(sender),
                sender == null ? "You" : sender.getName(),

                friendId(receiver),
                receiver == null ? "You" : receiver.getName(),

                settlement.getAmount(),
                settlement.getNote(),
                settlement.getSettledAt(),
                settlement.getCreatedAt(),
                settlement.getLinkedTransaction()==null?null:settlement.getLinkedTransaction().getId()
        );
    }
}
