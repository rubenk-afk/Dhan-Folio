
package com.pennypilot.service;

import com.pennypilot.dto.GroupBalanceResponse;
import com.pennypilot.dto.GroupBalanceResponse.ParticipantBalance;
import com.pennypilot.dto.GroupBalanceResponse.SuggestedPayment;

import com.pennypilot.entity.GroupSettlement;
import com.pennypilot.repository.GroupSettlementRepository;


import com.pennypilot.entity.ExpenseGroup;
import com.pennypilot.entity.Friend;
import com.pennypilot.entity.SharedExpense;
import com.pennypilot.entity.SharedExpenseSplit;

import com.pennypilot.repository.ExpenseGroupRepository;
import com.pennypilot.repository.GroupMemberRepository;
import com.pennypilot.repository.SharedExpenseRepository;
import com.pennypilot.repository.SharedExpenseSplitRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.*;

@Service
public class GroupBalanceService {

    private static final String OWNER_KEY = "OWNER";


    private final GroupSettlementRepository settlementRepository;


    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final SharedExpenseRepository expenseRepository;
    private final SharedExpenseSplitRepository splitRepository;


    public GroupBalanceService(
            ExpenseGroupRepository groupRepository,
            GroupMemberRepository memberRepository,
            SharedExpenseRepository expenseRepository,
            SharedExpenseSplitRepository splitRepository,
            GroupSettlementRepository settlementRepository) {

        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.expenseRepository = expenseRepository;
        this.splitRepository = splitRepository;
        this.settlementRepository = settlementRepository;
    }


    // ==========================================
    // 1. CALCULATE GROUP BALANCES
    // ==========================================

    @Transactional(readOnly = true)
    public GroupBalanceResponse getGroupBalances(
            Long userId,
            Long groupId) {

        // Verify authenticated user owns the group.
        ExpenseGroup group = groupRepository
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

        Map<String, Totals> ledger = new LinkedHashMap<>();

        // Group owner is always a participant.
        ledger.put(
                OWNER_KEY,
                new Totals(OWNER_KEY, null, "You")
        );

        // Include active members even if they have no expenses.
        memberRepository
                .findByExpenseGroup_IdAndActiveTrue(groupId)
                .forEach(member ->
                        getOrCreate(ledger, member.getFriend())
                );

        List<SharedExpense> expenses = expenseRepository
                .findByExpenseGroup_IdAndOwner_IdAndVoidedFalseOrderBySpentAtDesc(
                        groupId,
                        userId
                );

        BigDecimal totalExpenses = BigDecimal.ZERO;

        // ==========================================
        // 2. PROCESS EVERY EXPENSE
        // ==========================================

        for (SharedExpense expense : expenses) {

            BigDecimal amount = expense.getAmount();

            if (amount == null || amount.signum() <= 0) {
                throw new IllegalStateException(
                        "Invalid shared expense: " + expense.getId()
                );
            }

            totalExpenses = totalExpenses.add(amount);

            // Credit the person who paid.
            Totals payer = getOrCreate(
                    ledger,
                    expense.getPaidByFriend()
            );

            payer.totalPaid = payer.totalPaid.add(amount);

            // Debit each participant by their allocated share.
            List<SharedExpenseSplit> splits = splitRepository
                    .findBySharedExpense_IdOrderByIdAsc(
                            expense.getId()
                    );

            BigDecimal allocated = BigDecimal.ZERO;
            Set<String> seenParticipants = new HashSet<>();

            for (SharedExpenseSplit split : splits) {

                Friend friend = split.getFriend();

                String expectedKey = friend == null
                        ? OWNER_KEY
                        : "FRIEND:" + friend.getId();

                // Protect against inconsistent stored records.
                if (!expectedKey.equals(split.getParticipantKey())) {
                    throw new IllegalStateException(
                            "Invalid participant key for expense " +
                                    expense.getId()
                    );
                }

                if (!seenParticipants.add(expectedKey)) {
                    throw new IllegalStateException(
                            "Duplicate participant in expense " +
                                    expense.getId()
                    );
                }

                BigDecimal share = split.getAmount();

                if (share == null || share.signum() <= 0) {
                    throw new IllegalStateException(
                            "Invalid split amount in expense " +
                                    expense.getId()
                    );
                }

                Totals participant = getOrCreate(
                        ledger,
                        friend
                );

                participant.totalShare =
                        participant.totalShare.add(share);

                allocated = allocated.add(share);
            }

            // Never silently accept an unbalanced expense.
            if (allocated.compareTo(amount) != 0) {
                throw new IllegalStateException(
                        "Split total does not match expense " +
                                expense.getId()
                );
            }
        }


// ==========================================
// APPLY RECORDED SETTLEMENTS
// ==========================================

        List<GroupSettlement> settlements =
                settlementRepository
                        .findByExpenseGroup_IdAndOwner_IdAndVoidedFalseOrderBySettledAtDesc(
                                groupId,
                                userId
                        );

        for (GroupSettlement settlement : settlements) {

            BigDecimal amount = settlement.getAmount();

            if (amount == null || amount.signum() <= 0) {
                throw new IllegalStateException(
                        "Invalid settlement: " + settlement.getId()
                );
            }

            Friend sender = settlement.getFromFriend();
            Friend receiver = settlement.getToFriend();

            String senderKey = sender == null
                    ? OWNER_KEY
                    : "FRIEND:" + sender.getId();

            String receiverKey = receiver == null
                    ? OWNER_KEY
                    : "FRIEND:" + receiver.getId();

            if (senderKey.equals(receiverKey)) {
                throw new IllegalStateException(
                        "Settlement payer and receiver cannot match"
                );
            }

            Totals from = getOrCreate(ledger, sender);
            Totals to = getOrCreate(ledger, receiver);

            // A repayment moves the sender's net balance
            // toward zero and reduces the receiver's credit.
            from.totalSettledOut =
                    from.totalSettledOut.add(amount);

            to.totalSettledIn =
                    to.totalSettledIn.add(amount);
        }

        // ==========================================
        // 3. BUILD PARTICIPANT BALANCES
        // ==========================================

        List<Totals> sorted = new ArrayList<>(
                ledger.values()
        );

        sorted.sort((a, b) -> {

            if (a.key.equals(OWNER_KEY)) return -1;
            if (b.key.equals(OWNER_KEY)) return 1;

            int nameComparison =
                    String.CASE_INSENSITIVE_ORDER.compare(
                            a.name,
                            b.name
                    );

            return nameComparison != 0
                    ? nameComparison
                    : a.key.compareTo(b.key);
        });

        List<ParticipantBalance> balances =
                new ArrayList<>();

        BigDecimal combinedNet = BigDecimal.ZERO;

        for (Totals participant : sorted) {

            BigDecimal net = participant.netBalance();

            combinedNet = combinedNet.add(net);

            balances.add(
                    new ParticipantBalance(
                            participant.key,
                            participant.friendId,
                            participant.name,
                            participant.totalPaid,
                            participant.totalShare,
                            net
                    )
            );
        }

        // All group balances must sum to zero.
        if (combinedNet.compareTo(BigDecimal.ZERO) != 0) {
            throw new IllegalStateException(
                    "Group ledger does not balance"
            );
        }

        // ==========================================
        // 4. GENERATE SUGGESTED PAYMENTS
        // ==========================================

        List<SuggestedPayment> suggestions =
                calculateSuggestedPayments(sorted);

        return new GroupBalanceResponse(
                group.getId(),
                group.getName(),
                totalExpenses,
                balances,
                suggestions
        );
    }

    // ==========================================
    // 5. SETTLEMENT SUGGESTIONS
    // ==========================================

    private List<SuggestedPayment> calculateSuggestedPayments(
            List<Totals> participants) {

        List<RemainingBalance> debtors = new ArrayList<>();
        List<RemainingBalance> creditors = new ArrayList<>();

        for (Totals participant : participants) {

            BigDecimal net = participant.netBalance();

            if (net.signum() < 0) {

                debtors.add(
                        new RemainingBalance(
                                participant,
                                net.negate()
                        )
                );

            } else if (net.signum() > 0) {

                creditors.add(
                        new RemainingBalance(
                                participant,
                                net
                        )
                );
            }
        }

        List<SuggestedPayment> suggestions =
                new ArrayList<>();

        int debtorIndex = 0;
        int creditorIndex = 0;

        while (debtorIndex < debtors.size()
                && creditorIndex < creditors.size()) {

            RemainingBalance debtor =
                    debtors.get(debtorIndex);

            RemainingBalance creditor =
                    creditors.get(creditorIndex);

            BigDecimal payment = debtor.remaining.min(
                    creditor.remaining
            );

            if (payment.signum() > 0) {

                suggestions.add(
                        new SuggestedPayment(
                                debtor.participant.key,
                                debtor.participant.name,
                                creditor.participant.key,
                                creditor.participant.name,
                                payment
                        )
                );
            }

            debtor.remaining =
                    debtor.remaining.subtract(payment);

            creditor.remaining =
                    creditor.remaining.subtract(payment);

            if (debtor.remaining.signum() == 0) {
                debtorIndex++;
            }

            if (creditor.remaining.signum() == 0) {
                creditorIndex++;
            }
        }

        return suggestions;
    }

    // ==========================================
    // 6. PARTICIPANT HELPERS
    // ==========================================

    private Totals getOrCreate(
            Map<String, Totals> ledger,
            Friend friend) {

        if (friend == null) {
            return ledger.computeIfAbsent(
                    OWNER_KEY,
                    key -> new Totals(
                            OWNER_KEY,
                            null,
                            "You"
                    )
            );
        }

        String key = "FRIEND:" + friend.getId();

        return ledger.computeIfAbsent(
                key,
                ignored -> new Totals(
                        key,
                        friend.getId(),
                        friend.getName()
                )
        );
    }

    // ==========================================
    // 7. INTERNAL CALCULATION CLASSES
    // ==========================================

    private static final class Totals {

        private final String key;
        private final Long friendId;
        private final String name;

        private BigDecimal totalPaid = BigDecimal.ZERO;
        private BigDecimal totalShare = BigDecimal.ZERO;

        private BigDecimal totalSettledOut = BigDecimal.ZERO;
        private BigDecimal totalSettledIn = BigDecimal.ZERO;


        private Totals(
                String key,
                Long friendId,
                String name) {

            this.key = key;
            this.friendId = friendId;
            this.name = name;
        }


        private BigDecimal netBalance() {
            return totalPaid
                    .subtract(totalShare)
                    .add(totalSettledOut)
                    .subtract(totalSettledIn);
        }

    }

    private static final class RemainingBalance {

        private final Totals participant;
        private BigDecimal remaining;

        private RemainingBalance(
                Totals participant,
                BigDecimal remaining) {

            this.participant = participant;
            this.remaining = remaining;
        }
    }
}
