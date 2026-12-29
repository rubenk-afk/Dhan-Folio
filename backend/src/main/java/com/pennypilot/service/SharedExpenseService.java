
package com.pennypilot.service;

import com.pennypilot.dto.*;
import com.pennypilot.entity.*;
import com.pennypilot.repository.*;

import jakarta.persistence.EntityManager;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import jakarta.persistence.LockModeType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
public class SharedExpenseService {

    private static final BigDecimal ONE_PAISA =
            new BigDecimal("0.01");

    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final FriendRepository friendRepository;
    private final SharedExpenseRepository expenseRepository;
    private final SharedExpenseSplitRepository splitRepository;
    private final GroupSettlementRepository settlementRepository;
    private final EntityManager entityManager;
    private final CategoryRepository categories;


    public SharedExpenseService(
            ExpenseGroupRepository groupRepository,
            GroupMemberRepository memberRepository,
            FriendRepository friendRepository,
            SharedExpenseRepository expenseRepository,
            SharedExpenseSplitRepository splitRepository,
            GroupSettlementRepository settlementRepository,
            EntityManager entityManager,
            CategoryRepository categories) {

        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.friendRepository = friendRepository;
        this.expenseRepository = expenseRepository;
        this.splitRepository = splitRepository;
        this.settlementRepository = settlementRepository;
        this.entityManager = entityManager;
        this.categories = categories;
    }


    // ==========================================
    // 1. CREATE SHARED EXPENSE
    // ==========================================

    @Transactional
    public SharedExpenseResponse createExpense(
            Long userId,
            Long groupId,
            CreateSharedExpenseRequest request) {

        ExpenseGroup group = entityManager.find(ExpenseGroup.class, groupId, LockModeType.PESSIMISTIC_WRITE);
        if (group == null || group.isArchived() || !group.getOwner().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Group not found");
        }

        String title = request.title() == null
                ? ""
                : request.title().trim();

        if (title.isBlank() || title.length() > 120) {
            throw badRequest("Invalid expense title");
        }

        String description = request.description();

        if (description != null) {
            description = description.trim();
        }

        if (description != null && description.length() > 500) {
            throw badRequest("Description is too long");
        }

        BigDecimal total = validateMoney(
                request.amount(),
                "Invalid expense amount"
        );

        List<SharedExpenseParticipantRequest> participants =
                request.participants();

        if (participants == null ||
                participants.isEmpty() ||
                participants.size() > 100) {

            throw badRequest(
                    "An expense requires 1 to 100 participants"
            );
        }

        if (request.splitMode() == null) {
            throw badRequest("Split mode is required");
        }

        // Validate payer.
        Friend payer = null;

        if (request.paidByFriendId() != null) {
            payer = findActiveGroupFriend(
                    userId,
                    groupId,
                    request.paidByFriendId()
            );
        }

        // Optionally link an existing personal transaction.
        Transaction sourceTransaction = null;

        if (request.sourceTransactionId() != null) {

            if (payer != null) {
                throw badRequest(
                        "Only owner-paid expenses can link " +
                                "to a personal transaction"
                );
            }

            sourceTransaction = entityManager.find(
                    Transaction.class,
                    request.sourceTransactionId(), LockModeType.PESSIMISTIC_WRITE
            );

            if (sourceTransaction == null ||
                    !sourceTransaction.getUser()
                            .getId().equals(userId)) {

                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Transaction not found"
                );
            }

            if (sourceTransaction.getType()
                    != TransactionType.EXPENSE) {

                throw badRequest(
                        "Source transaction must be an expense"
                );
            }
            if(sourceTransaction.getNativeAmount()!=null)
                throw badRequest("Foreign-currency payments cannot yet link to shared expenses");

            if (sourceTransaction.getAmount()
                    .compareTo(total) != 0) {

                throw badRequest(
                        "Source transaction amount must match " +
                                "the shared expense amount"
                );
            }

            if (expenseRepository.existsBySourceTransaction_Id(
                    sourceTransaction.getId())) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Transaction is already linked"
                );
            }
        }

        // Validate all participants before writing.
        Set<String> participantKeys = new HashSet<>();
        List<Friend> participantFriends = new ArrayList<>();

        for (SharedExpenseParticipantRequest participant
                : participants) {

            if (participant == null) {
                throw badRequest("Invalid participant");
            }

            Long friendId = participant.friendId();

            String key = friendId == null
                    ? "OWNER"
                    : "FRIEND:" + friendId;

            if (!participantKeys.add(key)) {
                throw badRequest(
                        "Duplicate participant: " + key
                );
            }

            Friend friend = friendId == null
                    ? null
                    : findActiveGroupFriend(
                    userId,
                    groupId,
                    friendId
            );

            participantFriends.add(friend);
        }

        // Calculate exact amounts for every participant.
        List<BigDecimal> amounts = calculateSplits(
                total,
                request.splitMode(),
                participants
        );

        // Save expense record.
        SharedExpense expense = new SharedExpense();

        expense.setExpenseGroup(group);
        expense.setOwner(group.getOwner());
        expense.setTitle(title);
        expense.setDescription(description);
        expense.setAmount(total);
        expense.setPaidByFriend(payer);
        expense.setSourceTransaction(sourceTransaction);
        expense.setSpentAt(request.spentAt());
        expense.setSplitMode(request.splitMode().name());
        if (request.categoryId() != null) {
            Category category = categories.findByIdAndUser_Id(request.categoryId(), userId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found"));
            if (category.isArchived()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Archived categories cannot be used");
            if (category.getType() != TransactionType.EXPENSE) throw badRequest("Choose an expense category");
            expense.setCategory(category);
        }

        expense = expenseRepository.saveAndFlush(expense);

        // Save all splits in the same database transaction.
        List<SharedExpenseSplit> splits = new ArrayList<>();

        for (int i = 0; i < participants.size(); i++) {

            Friend friend = participantFriends.get(i);

            SharedExpenseSplit split =
                    new SharedExpenseSplit();

            split.setSharedExpense(expense);
            split.setFriend(friend);

            split.setParticipantKey(
                    friend == null
                            ? "OWNER"
                            : "FRIEND:" + friend.getId()
            );

            split.setAmount(amounts.get(i));

            splits.add(split);
        }

        splitRepository.saveAllAndFlush(splits);

        return toResponse(expense);
    }

    // ==========================================
    // 2. LIST GROUP EXPENSES
    // ==========================================

    @Transactional(readOnly = true)
    public List<SharedExpenseResponse> getExpenses(
            Long userId,
            Long groupId) {

        findOwnedGroup(userId, groupId);

        return expenseRepository
                .findByExpenseGroup_IdAndOwner_IdAndVoidedFalseOrderBySpentAtDesc(
                        groupId,
                        userId
                )
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // ==========================================
    // 3. GET ONE EXPENSE
    // ==========================================

    @Transactional(readOnly = true)
    public SharedExpenseResponse getExpense(
            Long userId,
            Long groupId,
            Long expenseId) {

        findOwnedGroup(userId, groupId);

        SharedExpense expense = findOwnedExpense(
                userId,
                groupId,
                expenseId
        );

        return toResponse(expense);
    }

    // ==========================================
    // 4. VOID SHARED EXPENSE
    // ==========================================

    @Transactional
    public void voidExpense(
            Long userId,
            Long groupId,
            Long expenseId) {

        // Lock the group to coordinate with
        // settlement creation and voiding.
        ExpenseGroup group = entityManager.find(
                ExpenseGroup.class,
                groupId,
                LockModeType.PESSIMISTIC_WRITE
        );

        // Validate group ownership.
        if (group == null
                || group.isArchived()
                || !group.getOwner().getId().equals(userId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Group not found"
            );
        }

        // Verify the expense exists and belongs
        // to the authenticated user's group.
        SharedExpense expense = findOwnedExpense(
                userId,
                groupId,
                expenseId
        );

        // Prevent invalidating already-recorded
        // repayments in the group.
        boolean hasSettlements = settlementRepository
                .existsByExpenseGroup_IdAndOwner_IdAndVoidedFalse(
                        groupId,
                        userId
                );

        if (hasSettlements) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot void a shared expense while " +
                            "the group has active settlements"
            );
        }

        // Preserve the expense and split history.
        expense.setVoided(true);

        // No personal account balance is modified.
    }


    // ==========================================
    // 5. SPLIT CALCULATIONS
    // ==========================================

    private List<BigDecimal> calculateSplits(
            BigDecimal total,
            SharedSplitMode mode,
            List<SharedExpenseParticipantRequest> participants) {

        int count = participants.size();

        List<BigDecimal> amounts = new ArrayList<>();

        if (mode == SharedSplitMode.EQUAL) {

            for (SharedExpenseParticipantRequest participant
                    : participants) {

                if (participant.amount() != null || participant.portion() != null) {
                    throw badRequest(
                            "Do not provide individual amounts " +
                                    "for EQUAL splits"
                    );
                }
            }

            if (total.compareTo(
                    ONE_PAISA.multiply(
                            BigDecimal.valueOf(count)
                    )) < 0) {

                throw badRequest(
                        "Expense amount is too small " +
                                "for this many participants"
                );
            }

            BigDecimal base = total.divide(
                    BigDecimal.valueOf(count),
                    2,
                    RoundingMode.DOWN
            );

            BigDecimal remainder = total.subtract(
                    base.multiply(BigDecimal.valueOf(count))
            );

            int extraPaise = remainder
                    .movePointRight(2)
                    .intValueExact();

            for (int i = 0; i < count; i++) {

                BigDecimal share = base;

                // Give leftover paisa to the first participants.
                if (i < extraPaise) {
                    share = share.add(ONE_PAISA);
                }

                amounts.add(share);
            }

            return amounts;
        }

        if (mode == SharedSplitMode.EXACT) {

            BigDecimal sum = BigDecimal.ZERO;

            for (SharedExpenseParticipantRequest participant
                    : participants) {

                if (participant.portion() != null) throw badRequest("Exact splits require amounts only");
                BigDecimal share = validateMoney(
                        participant.amount(),
                        "Invalid custom split amount"
                );

                amounts.add(share);
                sum = sum.add(share);
            }

            if (sum.compareTo(total) != 0) {
                throw badRequest(
                        "Split amounts must equal the expense total"
                );
            }

            return amounts;
        }

        List<BigDecimal> portions = new ArrayList<>(count);
        BigDecimal portionTotal = BigDecimal.ZERO;
        for (var participant : participants) {
            BigDecimal portion = participant.portion();
            if (participant.amount() != null || portion == null || portion.signum() <= 0 ||
                    portion.scale() > 4 || portion.compareTo(new BigDecimal("1000000000")) >= 0) {
                throw badRequest("Enter a positive portion for each participant");
            }
            portions.add(portion);
            portionTotal = portionTotal.add(portion);
        }
        if (mode == SharedSplitMode.PERCENTAGE && portionTotal.compareTo(BigDecimal.valueOf(100)) != 0) {
            throw badRequest("Percentages must add up to 100");
        }

        // Allocate paise by largest fractional remainder, with input order breaking ties.
        BigDecimal totalPaise = total.movePointRight(2);
        List<BigDecimal> remainders = new ArrayList<>(count);
        List<Integer> byRemainder = new ArrayList<>(count);
        BigDecimal unassigned = totalPaise;
        for (int i = 0; i < count; i++) {
            BigDecimal[] share = totalPaise.multiply(portions.get(i)).divideAndRemainder(portionTotal);
            amounts.add(share[0].movePointLeft(2).setScale(2));
            remainders.add(share[1]);
            byRemainder.add(i);
            unassigned = unassigned.subtract(share[0]);
        }
        byRemainder.sort(Comparator.<Integer, BigDecimal>comparing(remainders::get).reversed());
        for (int i = 0; i < unassigned.intValueExact(); i++) {
            int index = byRemainder.get(i);
            amounts.set(index, amounts.get(index).add(ONE_PAISA));
        }
        if (amounts.stream().anyMatch(amount -> amount.signum() == 0)) {
            throw badRequest("Every calculated share must be at least one paisa");
        }
        return amounts;
    }

    // ==========================================
    // 6. VALIDATION & OWNERSHIP
    // ==========================================

    private ExpenseGroup findOwnedGroup(
            Long userId,
            Long groupId) {

        return groupRepository
                .findByIdAndOwner_IdAndArchivedFalse(
                        groupId,
                        userId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Group not found"
                        )
                );
    }

    private SharedExpense findOwnedExpense(
            Long userId,
            Long groupId,
            Long expenseId) {

        SharedExpense expense = expenseRepository
                .findByIdAndOwner_IdAndVoidedFalse(
                        expenseId,
                        userId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Shared expense not found"
                        )
                );

        if (!expense.getExpenseGroup().getId()
                .equals(groupId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Shared expense not found"
            );
        }

        return expense;
    }

    private Friend findActiveGroupFriend(
            Long userId,
            Long groupId,
            Long friendId) {

        Friend friend = friendRepository
                .findByIdAndOwner_IdAndArchivedFalse(
                        friendId,
                        userId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Friend not found"
                        )
                );

        boolean isMember = memberRepository
                .existsByExpenseGroup_IdAndFriend_IdAndActiveTrue(
                        groupId,
                        friendId
                );

        if (!isMember) {
            throw badRequest(
                    "Friend is not an active group member"
            );
        }

        return friend;
    }

    private BigDecimal validateMoney(
            BigDecimal value,
            String message) {

        if (value == null ||
                value.signum() <= 0 ||
                value.scale() > 2 ||
                value.precision() - value.scale() > 17) {

            throw badRequest(message);
        }

        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private ResponseStatusException badRequest(String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    // ==========================================
    // 7. RESPONSE MAPPER
    // ==========================================

    private SharedExpenseResponse toResponse(
            SharedExpense expense) {

        Friend payer = expense.getPaidByFriend();

        Long sourceTransactionId =
                expense.getSourceTransaction() == null
                        ? null
                        : expense.getSourceTransaction().getId();

        List<SharedExpenseSplitResponse> splits =
                splitRepository
                        .findBySharedExpense_IdOrderByIdAsc(
                                expense.getId()
                        )
                        .stream()
                        .map(split -> {

                            Friend friend = split.getFriend();

                            return new SharedExpenseSplitResponse(
                                    split.getId(),
                                    split.getParticipantKey(),
                                    friend == null
                                            ? null
                                            : friend.getId(),
                                    friend == null
                                            ? "You"
                                            : friend.getName(),
                                    split.getAmount()
                            );
                        })
                        .toList();

        return new SharedExpenseResponse(
                expense.getId(),
                expense.getExpenseGroup().getId(),
                expense.getTitle(),
                expense.getDescription(),
                expense.getAmount(),
                payer == null ? null : payer.getId(),
                payer == null ? "You" : payer.getName(),
                sourceTransactionId,
                expense.getSpentAt(),
                expense.getCreatedAt(),
                expense.isVoided(),
                splits,
                expense.getSplitMode(),
                expense.getCategory() == null ? null : expense.getCategory().getId(),
                expense.getCategory() == null ? null : expense.getCategory().getName()
        );
    }
}
