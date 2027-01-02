package com.pennypilot;

import com.pennypilot.dto.*;
import com.pennypilot.entity.*;
import com.pennypilot.repository.*;
import com.pennypilot.service.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import static org.junit.jupiter.api.Assertions.*;

class FinancialIntegrityTests extends MySqlIntegrationTest {
    @Autowired TransactionService transactions;
    @Autowired RefundService refunds;
    @Autowired BudgetService budgets;
    @Autowired AnalyticsService analytics;
    @Autowired AccountService accounts;
    @Autowired UpiCaptureService captures;
    @Autowired UpiReviewService reviews;
    @Autowired GroupSettlementService settlements;
    @Autowired SharedExpenseService expenses;
    @Autowired GroupBalanceService balances;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager tm;
    @Autowired AccountRepository accountRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired RefundRepository refundRepository;
    @Autowired UpiCaptureRepository captureRepository;
    Long user, other, bank, wallet, foreignAccount, group, friend;
    TransactionTemplate tx;

    @Test void linkedGroupCostUsesOwnerShareAndAttributesLateRefundToPurchaseMonth() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var previous=month.minusMonths(1);
        tx.executeWithoutResult(s->em.find(Account.class,bank).setBalance(new BigDecimal("5000")));
        var purchase=payment(TransactionType.EXPENSE,"4200",bank,null);
        purchase.setOccurredAt(previous.atDay(12).atTime(12,0)
                .atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant());
        Long id=transactions.createTransaction(user,purchase);
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Group meal",null,
                new BigDecimal("4200"),null,id,purchase.getOccurredAt(),SharedSplitMode.EXACT,
                List.of(new SharedExpenseParticipantRequest(null,new BigDecimal("1400")),
                        new SharedExpenseParticipantRequest(friend,new BigDecimal("2800")))));
        var before=analytics.report(user,previous.getYear(),previous.getMonthValue());
        assertEquals("4200.00",before.grossSpending());
        assertEquals("1400.00",before.personalCost().gross());
        assertEquals("0.00",analytics.report(other,previous.getYear(),previous.getMonthValue()).personalCost().net());
        refunds.createRefund(user,id,refund("1400"));
        var purchaseReport=analytics.report(user,previous.getYear(),previous.getMonthValue());
        assertEquals("466.67",purchaseReport.personalCost().purchasePeriodRefunds());
        assertEquals("933.33",purchaseReport.personalCost().net());
        var receiptReport=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("1400.00",receiptReport.refunds());
        assertEquals("0.00",receiptReport.personalCost().purchasePeriodRefunds());
    }

    @Test void personalShareBudgetReplacesLinkedCashAndRecalculatesRolloverAfterRefund() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var previous=month.minusMonths(1);
        Long category=expenseCategory();
        tx.executeWithoutResult(s->em.find(Account.class,bank).setBalance(new BigDecimal("5000")));
        budget(category,previous,"2000",RolloverMode.NONE,null,null);
        budget(category,month,"1000",RolloverMode.FULL,null,null);
        var purchase=payment(TransactionType.EXPENSE,"1200",bank,null);
        purchase.setCategoryId(category);
        purchase.setOccurredAt(previous.atDay(12).atTime(12,0)
                .atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant());
        Long id=transactions.createTransaction(user,purchase);
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Group meal",null,
                new BigDecimal("1200"),null,id,purchase.getOccurredAt(),SharedSplitMode.EXACT,
                List.of(new SharedExpenseParticipantRequest(null,new BigDecimal("400")),
                        new SharedExpenseParticipantRequest(friend,new BigDecimal("800")))));
        var cash=budgets.getMonthlyBudgets(user,previous.getYear(),previous.getMonthValue()).getFirst();
        assertEquals("CASH_BASED",cash.getSpendingBasis());
        assertEquals("1200.00",cash.getExactSpent());
        tx.executeWithoutResult(s->em.find(User.class,user).preferences("PERSONAL_SHARE",false));
        var share=budgets.getMonthlyBudgets(user,previous.getYear(),previous.getMonthValue()).getFirst();
        assertEquals("PERSONAL_SHARE",share.getSpendingBasis());
        assertEquals("400.00",share.getExactGross());
        assertEquals("400.00",share.getExactSpent());
        assertEquals("1600.00",budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue())
                .getFirst().getExactCarryIn());
        refunds.createRefund(user,id,refund("300"));
        var after=budgets.getMonthlyBudgets(user,previous.getYear(),previous.getMonthValue()).getFirst();
        assertEquals("100.00",after.getExactRefunded());
        assertEquals("300.00",after.getExactSpent());
        assertEquals("1700.00",budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue())
                .getFirst().getExactCarryIn());
        assertEquals("300.00",analytics.report(user,month.getYear(),month.getMonthValue()).refunds());
        assertEquals("0.00",budgets.getMonthlyBudgets(other,month.getYear(),month.getMonthValue())
                .stream().findFirst().map(BudgetResponse::getExactSpent).orElse("0.00"));
    }

    @Test void categorizedFriendPaidBillUsesOwnerShareOnlyInPersonalBudget() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        Long category=expenseCategory();
        budget(category,month,"100",RolloverMode.NONE,null,null);
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Taxi",null,
                new BigDecimal("30"),friend,null,null,SharedSplitMode.EQUAL,
                List.of(new SharedExpenseParticipantRequest(null,null),
                        new SharedExpenseParticipantRequest(friend,null))));
        assertEquals("0.00",budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue())
                .getFirst().getExactSpent());
        // A category is required before an unlinked bill can affect its budget.
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Dinner",null,
                new BigDecimal("40"),friend,null,null,SharedSplitMode.EQUAL,
                List.of(new SharedExpenseParticipantRequest(null,null),
                        new SharedExpenseParticipantRequest(friend,null)),category));
        tx.executeWithoutResult(s->em.find(User.class,user).preferences("PERSONAL_SHARE",false));
        assertEquals("20.00",budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue())
                .getFirst().getExactSpent());
    }

    @Test void friendOnlyLinkedBillAndRefundDoNotBecomeOwnersPersonalCost() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        Long category=expenseCategory();
        budget(category,month,"100",RolloverMode.NONE,null,null);
        var purchase=payment(TransactionType.EXPENSE,"60",bank,null);
        purchase.setCategoryId(category);
        Long id=transactions.createTransaction(user,purchase);
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Friend meal",null,
                new BigDecimal("60"),null,id,null,SharedSplitMode.EQUAL,
                List.of(new SharedExpenseParticipantRequest(friend,null))));
        refunds.createRefund(user,id,refund("20"));
        tx.executeWithoutResult(s->em.find(User.class,user).preferences("PERSONAL_SHARE",false));
        var result=budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue()).getFirst();
        assertEquals("0.00",result.getExactSpent());
        assertEquals("0.00",result.getExactRefunded());
        assertEquals("0.00",analytics.report(user,month.getYear(),month.getMonthValue()).personalCost().net());
    }

    @Test void matchedRepaymentReceivedAcrossMonthsPreservesCashAndPurchaseCost() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var previous=month.minusMonths(1);
        Long category=expenseCategory();
        tx.executeWithoutResult(s->em.find(Account.class,bank).setBalance(new BigDecimal("1000")));
        var purchase=payment(TransactionType.EXPENSE,"60",bank,null);
        purchase.setCategoryId(category);
        purchase.setOccurredAt(previous.atDay(12).atTime(12,0)
                .atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant());
        Long purchaseId=transactions.createTransaction(user,purchase);
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Lunch",null,
                new BigDecimal("60"),null,purchaseId,purchase.getOccurredAt(),SharedSplitMode.EXACT,
                List.of(new SharedExpenseParticipantRequest(null,new BigDecimal("20")),
                        new SharedExpenseParticipantRequest(friend,new BigDecimal("40")))));
        var settlement=settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"40",Instant.now()));
        Long receipt=transactions.createTransaction(user,payment(TransactionType.INCOME,"40",null,bank));
        amount("980",money(bank));
        var matched=settlements.matchCash(user,group,settlement.id(),new MatchGroupSettlementRequest(receipt,0L));
        assertEquals(receipt,matched.linkedTransactionId());
        assertEquals(receipt,settlements.matchCash(user,group,settlement.id(),
                new MatchGroupSettlementRequest(receipt,0L)).linkedTransactionId());
        amount("980",money(bank));
        var purchaseReport=analytics.report(user,previous.getYear(),previous.getMonthValue());
        assertEquals("20.00",purchaseReport.personalCost().net());
        var receiptReport=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("40.00",receiptReport.income());
        assertEquals("40.00",receiptReport.reimbursements().received());
        assertEquals("0.00",receiptReport.reimbursements().paid());
        assertEquals("40.00",receiptReport.reimbursements().receivedByCategory().getFirst().amount());
        assertEquals("0.00",receiptReport.reimbursements().unallocatedReceived());
        assertEquals("0.00",receiptReport.personalCost().net());
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Uncategorized bill",null,
                new BigDecimal("10"),friend,null,null,SharedSplitMode.EQUAL,
                List.of(new SharedExpenseParticipantRequest(null,null),
                        new SharedExpenseParticipantRequest(friend,null))));
        var uncertain=analytics.report(user,month.getYear(),month.getMonthValue()).reimbursements();
        assertTrue(uncertain.receivedByCategory().isEmpty());
        assertEquals("40.00",uncertain.unallocatedReceived());
        assertEquals("40.00",uncertain.received());
        status(409,()->transactions.trash(user,receipt,new TransactionMutationRequest(0L,UUID.randomUUID())));
        status(409,()->settlements.voidSettlement(user,group,settlement.id()));
        settlements.unlinkCash(user,group,settlement.id());
        assertNull(settlements.getSettlement(user,group,settlement.id()).linkedTransactionId());
        assertEquals("0.00",analytics.report(user,month.getYear(),month.getMonthValue())
                .reimbursements().unallocatedReceived());
        amount("980",money(bank));
    }

    @Test void confirmedUpiReceiptMatchesOnceWithoutAnotherCashMovement() {
        shared("80");
        var first=settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"20",Instant.now()));
        var second=settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"20",Instant.now()));
        var observation=new CreateUpiCaptureRequest(UUID.randomUUID(),UpiCaptureDirection.CREDIT,
                new BigDecimal("20"),"Friend","com.test.upi","REPAY20",Instant.now().minusSeconds(1));
        Long captureId=captures.createCapture(user,observation).response().id();
        amount("100",money(bank));
        var confirmed=reviews.review(user,confirm(captureId,false));
        Long cash=confirmed.linkedTransactionId();
        amount("120",money(bank));
        status(404,()->settlements.matchCash(other,group,first.id(),new MatchGroupSettlementRequest(cash,0L)));
        status(409,()->settlements.matchCash(user,group,first.id(),new MatchGroupSettlementRequest(cash,1L)));
        settlements.matchCash(user,group,first.id(),new MatchGroupSettlementRequest(cash,0L));
        assertEquals(cash,settlements.matchCash(user,group,first.id(),new MatchGroupSettlementRequest(cash,0L)).linkedTransactionId());
        status(409,()->settlements.matchCash(user,group,second.id(),new MatchGroupSettlementRequest(cash,0L)));
        amount("120",money(bank));
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        assertEquals("20.00",analytics.report(user,month.getYear(),month.getMonthValue()).reimbursements().received());
        settlements.unlinkCash(user,group,first.id());
        assertEquals("0.00",analytics.report(user,month.getYear(),month.getMonthValue()).reimbursements().received());
        amount("120",money(bank));
    }

    @Test void matchedOwnerRepaymentDoesNotCountTwiceAsPersonalCost() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var previous=month.minusMonths(1);
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Friend-paid taxi",null,
                new BigDecimal("50"),friend,null,previous.atDay(12).atTime(12,0)
                .atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant(),SharedSplitMode.EQUAL,
                List.of(new SharedExpenseParticipantRequest(null,null),
                        new SharedExpenseParticipantRequest(friend,null))));
        var settlement=settlements.createSettlement(user,group,
                new CreateGroupSettlementRequest(UUID.randomUUID(),null,friend,new BigDecimal("25"),null,null));
        Long cash=transactions.createTransaction(user,payment(TransactionType.EXPENSE,"25",bank,null));
        assertEquals("25.00",analytics.report(user,month.getYear(),month.getMonthValue()).personalCost().net());
        settlements.matchCash(user,group,settlement.id(),new MatchGroupSettlementRequest(cash,0L));
        var report=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("25.00",report.grossSpending());
        assertEquals("25.00",report.reimbursements().paid());
        assertEquals("25.00",report.reimbursements().unallocatedPaid());
        assertEquals("0.00",report.personalCost().net());
        assertEquals("25.00",analytics.report(user,previous.getYear(),previous.getMonthValue()).personalCost().net());
        amount("75",money(bank));
        Long wrong=transactions.createTransaction(user,payment(TransactionType.EXPENSE,"24",bank,null));
        status(409,()->settlements.matchCash(user,group,settlement.id(),new MatchGroupSettlementRequest(wrong,0L)));
        amount("51",money(bank));
    }

    @Test void partialCashReceiptsRecordGroupRepaymentsAtomicallyAcrossMonths() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var previous=month.minusMonths(1);
        tx.executeWithoutResult(s->em.find(Account.class,bank).setBalance(new BigDecimal("1000")));
        var purchase=payment(TransactionType.EXPENSE,"60",bank,null);
        purchase.setOccurredAt(previous.atDay(12).atTime(12,0)
                .atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant());
        Long purchaseId=transactions.createTransaction(user,purchase);
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Shared lunch",null,
                new BigDecimal("60"),null,purchaseId,purchase.getOccurredAt(),SharedSplitMode.EXACT,
                List.of(new SharedExpenseParticipantRequest(null,new BigDecimal("20")),
                        new SharedExpenseParticipantRequest(friend,new BigDecimal("40")))));
        Long firstCash=transactions.createTransaction(user,payment(TransactionType.INCOME,"15",null,bank));
        Long secondCash=transactions.createTransaction(user,payment(TransactionType.INCOME,"25",null,bank));
        var firstRequest=new CreateMatchedGroupSettlementRequest(settlement(UUID.randomUUID(),"15",null),
                new MatchGroupSettlementRequest(firstCash,0L));
        var first=settlements.createFromCashEntry(user,group,firstRequest);
        assertEquals(firstCash,first.linkedTransactionId());
        assertEquals(first.id(),settlements.createFromCashEntry(user,group,firstRequest).id());
        var second=settlements.createFromCashEntry(user,group,new CreateMatchedGroupSettlementRequest(
                settlement(UUID.randomUUID(),"25",null),new MatchGroupSettlementRequest(secondCash,0L)));
        assertEquals(secondCash,second.linkedTransactionId());
        assertEquals(2,settlements.getSettlements(user,group).size());
        amount("980",money(bank));
        assertEquals("20.00",analytics.report(user,previous.getYear(),previous.getMonthValue()).personalCost().net());
        var receiptReport=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("40.00",receiptReport.income());
        assertEquals("40.00",receiptReport.reimbursements().received());
        assertEquals("0.00",receiptReport.personalCost().net());
        status(409,()->transactions.trash(user,firstCash,new TransactionMutationRequest(0L,UUID.randomUUID())));
        status(409,()->settlements.voidSettlement(user,group,first.id()));
        settlements.unlinkCash(user,group,first.id());
        assertEquals("0.00",analytics.report(user,month.getYear(),month.getMonthValue()).personalCost().net());
        assertEquals("25.00",analytics.report(user,month.getYear(),month.getMonthValue()).reimbursements().received());
        amount("980",money(bank));
    }

    @Test void invalidPartialCashMatchRollsBackSettlementAndBlocksCrossUserAndDuplicate() {
        shared("100");
        Long cash=transactions.createTransaction(user,payment(TransactionType.INCOME,"15",null,bank));
        var wrong=new CreateMatchedGroupSettlementRequest(settlement(UUID.randomUUID(),"16",null),
                new MatchGroupSettlementRequest(cash,0L));
        status(409,()->settlements.createFromCashEntry(user,group,wrong));
        assertTrue(settlements.getSettlements(user,group).isEmpty());
        assertEquals("50.00",balances.getGroupBalances(user,group).suggestedPayments().getFirst().getExactAmount());
        var request=new CreateMatchedGroupSettlementRequest(settlement(UUID.randomUUID(),"15",null),
                new MatchGroupSettlementRequest(cash,0L));
        status(404,()->settlements.createFromCashEntry(other,group,request));
        var recorded=settlements.createFromCashEntry(user,group,request);
        var metadata=new UpdateTransactionRequest();metadata.setDescription("Reviewed partial cash entry");metadata.setExpectedRevision(0L);
        transactions.updateTransaction(user,cash,metadata);
        var stale=new UpdateTransactionRequest();stale.setDescription("Stale correction");stale.setExpectedRevision(0L);
        status(409,()->transactions.updateTransaction(user,cash,stale));
        var movedDate=new UpdateTransactionRequest();movedDate.setDescription("Changed cash date");movedDate.setExpectedRevision(1L);
        movedDate.setOccurredAt(java.time.Instant.now().minus(java.time.Duration.ofDays(2)));
        status(409,()->transactions.updateTransaction(user,cash,movedDate));
        assertEquals(recorded.id(),settlements.createFromCashEntry(user,group,request).id());
        status(409,()->settlements.createFromCashEntry(user,group,new CreateMatchedGroupSettlementRequest(
                settlement(UUID.randomUUID(),"15",null),new MatchGroupSettlementRequest(cash,0L))));
        assertEquals(1,settlements.getSettlements(user,group).size());
        assertEquals(cash,recorded.linkedTransactionId());
        amount("115",money(bank));
    }

    @Test void cashMatchingRejectsStaleForeignWrongAmountAndDuplicateEntries() {
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Two repayments",null,
                new BigDecimal("40"),null,null,null,SharedSplitMode.EQUAL,
                List.of(new SharedExpenseParticipantRequest(null,null),
                        new SharedExpenseParticipantRequest(friend,null))));
        var first=settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"10",Instant.now()));
        var second=settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"10",Instant.now()));
        Long cash=transactions.createTransaction(user,payment(TransactionType.INCOME,"10",null,bank));
        Long wrong=transactions.createTransaction(user,payment(TransactionType.INCOME,"11",null,bank));
        Long foreign=transactions.createTransaction(other,payment(TransactionType.INCOME,"10",null,foreignAccount));
        amount("121",money(bank));
        status(409,()->settlements.matchCash(user,group,first.id(),new MatchGroupSettlementRequest(cash,1L)));
        status(409,()->settlements.matchCash(user,group,first.id(),new MatchGroupSettlementRequest(wrong,0L)));
        status(404,()->settlements.matchCash(user,group,first.id(),new MatchGroupSettlementRequest(foreign,0L)));
        status(404,()->settlements.matchCash(other,group,first.id(),new MatchGroupSettlementRequest(cash,0L)));
        assertNull(settlements.getSettlement(user,group,first.id()).linkedTransactionId());
        settlements.matchCash(user,group,first.id(),new MatchGroupSettlementRequest(cash,0L));
        status(409,()->settlements.matchCash(user,group,second.id(),new MatchGroupSettlementRequest(cash,0L)));
        amount("121",money(bank));
    }

    @Test void reviewedCashAllocationAcrossRepaymentsNeverMovesCashTwice() {
        shared("100");
        var first=settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"10",null));
        var second=settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"15",null));
        var third=settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"10",null));
        Long cash=transactions.createTransaction(user,payment(TransactionType.INCOME,"30",null,bank));
        Long foreign=transactions.createTransaction(other,payment(TransactionType.INCOME,"30",null,foreignAccount));
        var selection=new AllocateGroupCashRequest(cash,0L,List.of(first.id(),second.id()));
        status(404,()->settlements.allocateCash(other,group,selection));
        status(404,()->settlements.allocateCash(user,group,new AllocateGroupCashRequest(foreign,0L,List.of(first.id(),second.id()))));
        status(400,()->settlements.allocateCash(user,group,new AllocateGroupCashRequest(cash,0L,List.of(first.id(),first.id()))));
        status(409,()->settlements.allocateCash(user,group,new AllocateGroupCashRequest(cash,1L,List.of(first.id(),second.id()))));
        assertEquals(2,settlements.allocateCash(user,group,selection).size());
        assertEquals(2,settlements.allocateCash(user,group,selection).size());
        assertEquals("25.00",settlements.cashAllocationTotals(user,group).get(cash));
        amount("130",money(bank));
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        assertEquals("25.00",analytics.report(user,month.getYear(),month.getMonthValue()).reimbursements().received());
        status(409,()->settlements.allocateCash(user,group,new AllocateGroupCashRequest(cash,0L,List.of(first.id(),third.id()))));
        assertNull(settlements.getSettlement(user,group,third.id()).linkedTransactionId());
        status(409,()->transactions.trash(user,cash,new TransactionMutationRequest(0L,UUID.randomUUID())));
        settlements.unlinkCash(user,group,first.id());
        assertEquals("15.00",settlements.cashAllocationTotals(user,group).get(cash));
        assertEquals("15.00",analytics.report(user,month.getYear(),month.getMonthValue()).reimbursements().received());
        status(409,()->transactions.trash(user,cash,new TransactionMutationRequest(0L,UUID.randomUUID())));
        settlements.unlinkCash(user,group,second.id());
        assertEquals("0.00",analytics.report(user,month.getYear(),month.getMonthValue()).reimbursements().received());
        amount("130",money(bank));
    }

    @Test void friendPaidSharedCostAddsOnlyOwnerShareWithoutChangingCashLedger() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        expenses.createExpense(user,group,new CreateSharedExpenseRequest("Taxi",null,
                new BigDecimal("30"),friend,null,null,SharedSplitMode.EQUAL,
                List.of(new SharedExpenseParticipantRequest(null,null),
                        new SharedExpenseParticipantRequest(friend,null))));
        var report=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("0.00",report.grossSpending());
        assertEquals("15.00",report.personalCost().net());
    }

    @BeforeEach void fixtures() {
        tx = new TransactionTemplate(tm);
        tx.executeWithoutResult(s -> {
            User u = new User("Test", UUID.randomUUID()+"@example.invalid", "not-a-login-hash"); em.persist(u); user=u.getId();
            User v = new User("Other", UUID.randomUUID()+"@example.invalid", "not-a-login-hash"); em.persist(v); other=v.getId();
            bank=account(u,"100.00"); wallet=account(u,"20.00"); foreignAccount=account(v,"100.00");
            ExpenseGroup g = new ExpenseGroup(); g.setOwner(u); g.setName("Test group"); em.persist(g); group=g.getId();
            Friend f = new Friend(); f.setOwner(u); f.setName("Friend"); em.persist(f); friend=f.getId();
            GroupMember m = new GroupMember(); m.setExpenseGroup(g); m.setFriend(f); em.persist(m);
        });
    }
    Long account(User u,String value) {
        Account a=new Account(); a.setUser(u); a.setName("Test account"); a.setType(AccountType.BANK); a.setBalance(new BigDecimal(value)); em.persist(a); return a.getId();
    }
    BigDecimal money(Long id) { return accountRepository.findById(id).orElseThrow().getBalance(); }
    void amount(String expected, BigDecimal actual) { assertEquals(0,new BigDecimal(expected).compareTo(actual)); }
    CreateTransactionRequest payment(TransactionType type,String value,Long from,Long to) {
        var r=new CreateTransactionRequest(); r.setType(type); r.setAmount(new BigDecimal(value)); r.setSourceAccountId(from); r.setDestinationAccountId(to); return r;
    }
    CreateRefundRequest refund(String value) { var r=new CreateRefundRequest(); r.setAmount(new BigDecimal(value)); return r; }
    Long expenseCategory() {return tx.execute(s->{Category c=new Category();c.setUser(em.getReference(User.class,user));
        c.setName("Food");c.setType(TransactionType.EXPENSE);em.persist(c);return c.getId();});}
    Long budget(Long category,java.time.YearMonth month,String limit,RolloverMode mode,
            java.time.LocalDate start,java.time.LocalDate end) {
        var request=new CreateBudgetRequest();request.setCategoryId(category);request.setYear(month.getYear());
        request.setMonth(month.getMonthValue());request.setLimitAmount(new BigDecimal(limit));
        request.setRolloverMode(mode);request.setPeriodStart(start);request.setPeriodEnd(end);
        return budgets.createBudget(user,request);
    }
    void status(int code, Runnable r) { assertEquals(code,assertThrows(ResponseStatusException.class,r::run).getStatusCode().value()); }
    List<Object> race(Supplier<?> a,Supplier<?> b) throws Exception {
        try(var pool=Executors.newFixedThreadPool(2)) {
            var gate=new CyclicBarrier(2);
            List<Future<Object>> jobs=new ArrayList<>();
            for(var job:List.of(a,b)) jobs.add(pool.submit(() -> {gate.await(5,TimeUnit.SECONDS); try{return job.get();}catch(ResponseStatusException e){return e.getStatusCode().value();}}));
            return List.of(jobs.get(0).get(15,TimeUnit.SECONDS),jobs.get(1).get(15,TimeUnit.SECONDS));
        }
    }
    Long expense(String value) { return transactions.createTransaction(user,payment(TransactionType.EXPENSE,value,bank,null)); }
    CreateUpiCaptureRequest capture(UUID event,String value,String ref,Instant at) {
        return new CreateUpiCaptureRequest(event,UpiCaptureDirection.DEBIT,new BigDecimal(value),"Merchant","com.test.upi",ref,at);
    }
    Long capture(String value,String ref) { return captures.createCapture(user,capture(UUID.randomUUID(),value,ref,Instant.now().minusSeconds(1))).response().id(); }
    UpiReviewRequest confirm(Long id, boolean allow) { return new UpiReviewRequest(id,UpiReviewAction.CONFIRM,bank,null,null,null,allow); }
    SharedExpenseResponse shared(String value) {
        return expenses.createExpense(user,group,new CreateSharedExpenseRequest("Meal",null,new BigDecimal(value),null,null,null,SharedSplitMode.EQUAL,List.of(new SharedExpenseParticipantRequest(null,null),new SharedExpenseParticipantRequest(friend,null))));
    }
    CreateGroupSettlementRequest settlement(UUID key,String value,Instant at) { return new CreateGroupSettlementRequest(key,friend,null,new BigDecimal(value),null,at); }

    @Test void proportionalSharedExpensesPreserveEveryPaisaAndPersonalBalance() {
        var percent = new CreateSharedExpenseRequest("Meal", null, new BigDecimal("10.01"), null, null,
                null, SharedSplitMode.PERCENTAGE, List.of(
                new SharedExpenseParticipantRequest(null, null, new BigDecimal("50")),
                new SharedExpenseParticipantRequest(friend, null, new BigDecimal("50"))));
        var split = expenses.createExpense(user, group, percent);
        assertEquals("PERCENTAGE", split.splitMode());
        amount("5.01", split.splits().get(0).amount());
        amount("5.00", split.splits().get(1).amount());
        var custom = new CreateSharedExpenseRequest("Taxi", null, new BigDecimal("9.01"), null, null,
                null, SharedSplitMode.CUSTOM, List.of(
                new SharedExpenseParticipantRequest(null, null, new BigDecimal("2")),
                new SharedExpenseParticipantRequest(friend, null, new BigDecimal("1"))));
        split = expenses.createExpense(user, group, custom);
        assertEquals("CUSTOM", split.splitMode());
        amount("6.01", split.splits().get(0).amount());
        amount("3.00", split.splits().get(1).amount());
        var invalid = new CreateSharedExpenseRequest("Meal", null, new BigDecimal("10.01"), null, null,
                null, SharedSplitMode.PERCENTAGE, custom.participants());
        status(400, () -> expenses.createExpense(user, group, invalid));
        assertEquals(2, expenses.getExpenses(user, group).size());
        amount("100", money(bank));
    }

    @Test void analyticsUsesOccurredDateAndKeepsRefundsOutOfIncome() {
        var day = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(3);
        var start = day.atStartOfDay(java.time.ZoneId.of("Asia/Kolkata")).toInstant();
        var request = payment(TransactionType.EXPENSE, "12.35", bank, null);
        request.setOccurredAt(start);
        request.setMerchant("Coffee shop");
        request.setNote("Expense evidence");
        request.setClientRequestId(UUID.randomUUID());
        var transaction = transactions.createTransaction(user, request);
        assertEquals(transaction, transactions.createTransaction(user, request));
        var details = transactions.getTransactionById(user, transaction);
        assertEquals(start, details.getOccurredAt());
        assertEquals("Coffee shop", details.getMerchant());
        var range = analytics.range(user, day, day);
        amount("0", range.summary().getTotalIncome());
        amount("12.35", range.summary().getNetExpenses());
        amount("12.35", range.categories().getFirst().getTotalSpent());
        amount("0", analytics.range(user, day.minusDays(1), day.minusDays(1)).summary().getNetExpenses());
        refunds.createRefund(user, transaction, refund("2.35"));
        range = analytics.range(user, day, day.plusDays(4));
        amount("0", range.summary().getTotalIncome());
        amount("10", range.summary().getNetExpenses());
        assertEquals(5, analytics.periods(user, day, day.plusDays(4), false).size());
        assertEquals(1, analytics.periods(user, day, day.plusDays(4), true).size());
    }

    @Test void transferConservesMoney() {
        transactions.createTransaction(user,payment(TransactionType.TRANSFER,"30.25",bank,wallet));
        amount("69.75",money(bank)); amount("50.25",money(wallet)); amount("120",money(bank).add(money(wallet)));
    }
    @Test void failedTransferIsAtomic() {
        status(409,()->transactions.createTransaction(user,payment(TransactionType.TRANSFER,"100.01",bank,wallet)));
        amount("100",money(bank)); amount("20",money(wallet)); assertTrue(transactions.getUserTransactions(user).isEmpty());
    }
    @ParameterizedTest @ValueSource(strings={"0","-1","1.001","100000000000000000.00"})
    void invalidMoneyRejected(String value) {status(400,()->expense(value)); amount("100",money(bank));}
    @Test void foreignAccountsCannotBeReadOrDebited() {
        status(404,()->transactions.createTransaction(user,payment(TransactionType.TRANSFER,"10",bank,foreignAccount)));
        Long id=expense("10"); status(404,()->transactions.getTransactionById(other,id));
        status(404,()->refunds.createRefund(other,id,refund("5"))); amount("100",money(foreignAccount));
    }
    @Test void concurrentExpensesCannotOverdraw() throws Exception {
        var result=race(()->expense("75"),()->expense("75"));
        assertEquals(1,result.stream().filter(x->Objects.equals(x,409)).count()); amount("25",money(bank)); assertEquals(1,transactions.getUserTransactions(user).size());
    }
    @Test void oppositeTransfersConserveBalances() throws Exception {
        var result=race(()->transactions.createTransaction(user,payment(TransactionType.TRANSFER,"10",bank,wallet)),()->transactions.createTransaction(user,payment(TransactionType.TRANSFER,"5",wallet,bank)));
        assertTrue(result.stream().allMatch(x->x instanceof Long)); amount("95",money(bank)); amount("25",money(wallet));
    }
    @Test void partialRefundsCannotExceedExpense() {
        Long id=expense("60"); refunds.createRefund(user,id,refund("15")); refunds.createRefund(user,id,refund("45"));
        status(409,()->refunds.createRefund(user,id,refund("0.01"))); amount("100",money(bank)); amount("60",refundRepository.getTotalRefunded(id,user));
        assertTrue(refunds.getRefunds(user,id).stream().anyMatch(row->"15.00".equals(row.exactAmount())));
    }
    @Test void concurrentRefundsCannotOverRefund() throws Exception {
        Long id=expense("60"); var result=race(()->refunds.createRefund(user,id,refund("40")),()->refunds.createRefund(user,id,refund("40")));
        assertEquals(1,result.stream().filter(x->Objects.equals(x,409)).count()); amount("80",money(bank)); amount("40",refundRepository.getTotalRefunded(id,user));
    }
    @Test void trashedExpenseCannotReceiveRefund() {
        Long id=expense("10");
        transactions.trash(user,id,new TransactionMutationRequest(0L,UUID.randomUUID()));
        status(404,()->refunds.createRefund(user,id,refund("2")));
        amount("100",money(bank));
        status(404,()->refunds.getRefunds(user,id));
    }
    @Test void incomeCannotBeRefunded() {
        Long id=transactions.createTransaction(user,payment(TransactionType.INCOME,"10",null,bank)); status(400,()->refunds.createRefund(user,id,refund("5"))); amount("110",money(bank));
    }
    @Test void accountRenameCannotOverwriteConcurrentBalance() throws Exception {
        var locked=new CountDownLatch(1); var release=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var writer=pool.submit(()->tx.executeWithoutResult(s->{
                Account a=em.find(Account.class,bank,LockModeType.PESSIMISTIC_WRITE); a.setBalance(new BigDecimal("75")); em.flush(); locked.countDown();
                try {if(!release.await(5,TimeUnit.SECONDS)) throw new IllegalStateException("release timeout");}catch(InterruptedException e){throw new RuntimeException(e);}
            }));
            assertTrue(locked.await(5,TimeUnit.SECONDS));
            var edit=pool.submit(()->{var r=new UpdateAccountRequest(); r.setName("Renamed"); accounts.updateAccount(user,bank,r);});
            try {assertThrows(TimeoutException.class,()->edit.get(300,TimeUnit.MILLISECONDS));} finally {release.countDown();}
            writer.get(5,TimeUnit.SECONDS); edit.get(5,TimeUnit.SECONDS);
        }
        amount("75",money(bank)); assertEquals("Renamed",accountRepository.findById(bank).orElseThrow().getName());
    }
    @Test void captureReplaySurvivesDatabaseTimestampPrecision() {
        var at=Instant.now().minusSeconds(1).with(java.time.temporal.ChronoField.NANO_OF_SECOND,123456789);
        var r=capture(UUID.randomUUID(),"3.21",null,at); var first=captures.createCapture(user,r);
        var replay=captures.createCapture(user,r); assertFalse(replay.created()); assertEquals(first.response().id(),replay.response().id()); amount("100",money(bank));
    }
    @Test void changedCaptureReplayRejected() {
        UUID key=UUID.randomUUID(); Instant at=Instant.now().minusSeconds(1); captures.createCapture(user,capture(key,"3",null,at));
        status(409,()->captures.createCapture(user,capture(key,"4",null,at)));
    }
    @Test void concurrentCaptureRetryCreatesOneObservation() throws Exception {
        var r=capture(UUID.randomUUID(),"7",null,Instant.now().minusSeconds(1));
        var result=race(()->captures.createCapture(user,r).response().id(),()->captures.createCapture(user,r).response().id());
        assertEquals(result.get(0),result.get(1)); assertEquals(1,captures.listCaptures(user,null,0,100).totalElements()); amount("100",money(bank));
    }
    @Test void concurrentConfirmationDebitsOnlyOnce() throws Exception {
        Long id=capture("9",null); var result=race(()->reviews.review(user,confirm(id,false)).id(),()->reviews.review(user,confirm(id,false)).id());
        assertEquals(1,result.stream().filter(x->Objects.equals(x,409)).count()); amount("91",money(bank)); assertEquals(1,transactions.getUserTransactions(user).size());
    }
    @Test void duplicateReferenceCannotBeConfirmedEvenWithOverride() {
        Long a=capture("9","ABC123"); reviews.review(user,confirm(a,false)); Long b=capture("9","abc123");
        assertEquals(UpiCaptureStatus.POSSIBLE_DUPLICATE,captures.getCapture(user,b).status()); status(409,()->reviews.review(user,confirm(b,true))); amount("91",money(bank));
    }
    @Test void possibleDuplicateRequiresExplicitOverride() {
        capture("9",null); Long b=capture("9",null); status(409,()->reviews.review(user,confirm(b,false))); reviews.review(user,confirm(b,true)); amount("91",money(bank));
    }
    @Test void linkExistingDoesNotChangeBalanceAndIsUnique() {
        Long id=expense("10"); Long a=capture("10",null); Long b=capture("10",null);
        reviews.review(user,new UpiReviewRequest(a,UpiReviewAction.LINK_EXISTING,null,null,id,null,false));
        status(409,()->reviews.review(user,new UpiReviewRequest(b,UpiReviewAction.LINK_EXISTING,null,null,id,null,false))); amount("90",money(bank));
    }
    @Test void batchFailureRollsBackEveryReviewAndBalance() {
        Long a=capture("10",null), b=capture("200",null);
        status(409,()->reviews.reviewBatch(user,new UpiBatchReviewRequest(List.of(confirm(a,false),confirm(b,false)))));
        assertEquals(UpiCaptureStatus.PENDING_REVIEW,captures.getCapture(user,a).status()); amount("100",money(bank)); assertTrue(transactions.getUserTransactions(user).isEmpty());
    }
    @Test void batchRejectsRepeatedIdsAndCrossUserCapture() {
        Long a=capture("10",null); status(400,()->reviews.reviewBatch(user,new UpiBatchReviewRequest(List.of(confirm(a,false),confirm(a,false)))));
        status(404,()->reviews.review(other,confirm(a,false))); status(404,()->captures.getCapture(other,a)); amount("100",money(bank));
    }
    @Test void unknownDirectionRequiresDismissal() {
        var r=new CreateUpiCaptureRequest(UUID.randomUUID(),UpiCaptureDirection.UNKNOWN,new BigDecimal("10"),null,"com.test.upi",null,Instant.now());
        Long id=captures.createCapture(user,r).response().id(); status(409,()->reviews.review(user,confirm(id,false)));
        var dismiss=new UpiReviewRequest(id,UpiReviewAction.DISMISS,null,null,null,null,false); reviews.review(user,dismiss); reviews.review(user,dismiss); amount("100",money(bank));
    }
    @Test void settlementReplaySurvivesTimestampPrecision() {
        shared("100"); var r=settlement(UUID.randomUUID(),"20",Instant.now().minusSeconds(5).with(java.time.temporal.ChronoField.NANO_OF_SECOND,123456789));
        var a=settlements.createSettlement(user,group,r); assertEquals(a.id(),settlements.createSettlement(user,group,r).id());
    }
    @Test void concurrentSettlementsCannotExceedDebt() throws Exception {
        shared("100"); var result=race(()->settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"40",null)).id(),()->settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"40",null)).id());
        assertEquals(1,result.stream().filter(x->Objects.equals(x,409)).count()); amount("10",balances.getGroupBalances(user,group).balances().getFirst().netBalance()); amount("100",money(bank));
    }
    @Test void concurrentSettlementRetryRecordsOnlyOnePayment() throws Exception {
        shared("100"); var r=settlement(UUID.randomUUID(),"20",null); var result=race(()->settlements.createSettlement(user,group,r).id(),()->settlements.createSettlement(user,group,r).id());
        assertEquals(result.get(0),result.get(1)); assertEquals(1,settlements.getSettlements(user,group).size());
    }
    @Test void settlementMismatchAndVoidedReplayConflict() {
        shared("100"); UUID key=UUID.randomUUID(); var a=settlements.createSettlement(user,group,settlement(key,"20",null));
        status(409,()->settlements.createSettlement(user,group,settlement(key,"21",null))); settlements.voidSettlement(user,group,a.id()); status(409,()->settlements.createSettlement(user,group,settlement(key,"20",null)));
    }
    @Test void settlementPreventsExpenseVoidUntilReversed() {
        var e=shared("100"); var s=settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"20",null));
        status(409,()->expenses.voidExpense(user,group,e.id())); settlements.voidSettlement(user,group,s.id()); expenses.voidExpense(user,group,e.id()); amount("0",balances.getGroupBalances(user,group).totalExpenses());
    }
    @Test void groupResourcesAreIsolated() {
        var e=shared("100"); status(404,()->balances.getGroupBalances(other,group)); status(404,()->expenses.getExpense(other,group,e.id())); status(404,()->settlements.createSettlement(other,group,settlement(UUID.randomUUID(),"10",null)));
    }
    @Test void equalSplitRemainderConservesEveryPaisa() {
        var e=shared("0.03"); amount("0.03",e.splits().stream().map(SharedExpenseSplitResponse::amount).reduce(BigDecimal.ZERO,BigDecimal::add));
        amount("0",balances.getGroupBalances(user,group).balances().stream().map(GroupBalanceResponse.ParticipantBalance::netBalance).reduce(BigDecimal.ZERO,BigDecimal::add));
    }

    @Test void concurrentTransactionRetryDebitsOnce() throws Exception {
        var r=payment(TransactionType.EXPENSE,"15",bank,null); r.setClientRequestId(UUID.randomUUID());
        var result=race(()->transactions.createTransaction(user,r),()->transactions.createTransaction(user,r));
        assertEquals(result.get(0),result.get(1)); amount("85",money(bank)); assertEquals(1,transactions.getUserTransactions(user).size());
    }
    @Test void transactionKeyRejectsDifferentPayloadButSurvivesMetadataEdit() {
        var r=payment(TransactionType.EXPENSE,"15",bank,null); r.setClientRequestId(UUID.randomUUID());
        Long id=transactions.createTransaction(user,r);
        var edit=new UpdateTransactionRequest(); edit.setDescription("Edited later");edit.setExpectedRevision(0L); transactions.updateTransaction(user,id,edit);
        assertEquals(id,transactions.createTransaction(user,r));
        r.setAmount(new BigDecimal("16")); status(409,()->transactions.createTransaction(user,r)); amount("85",money(bank));
    }
    @Test void failedRequestDoesNotConsumeIdempotencyKey() {
        var r=payment(TransactionType.EXPENSE,"101",bank,null); r.setClientRequestId(UUID.randomUUID());
        status(409,()->transactions.createTransaction(user,r));
        transactions.createTransaction(user,payment(TransactionType.INCOME,"10",null,bank));
        transactions.createTransaction(user,r); amount("9",money(bank));
    }
    @Test void concurrentRefundRetryCreditsOnce() throws Exception {
        Long id=expense("60"); var r=refund("20"); r.setClientRequestId(UUID.randomUUID());
        var result=race(()->refunds.createRefund(user,id,r),()->refunds.createRefund(user,id,r));
        assertEquals(result.get(0),result.get(1)); amount("60",money(bank)); amount("20",refundRepository.getTotalRefunded(id,user));
    }
    @Test void refundKeyCannotBeReusedForAnotherExpenseOrAmount() {
        Long a=expense("20"),b=expense("20");var r=refund("5");r.setClientRequestId(UUID.randomUUID());
        Long id=refunds.createRefund(user,a,r); assertEquals(id,refunds.createRefund(user,a,r));
        status(409,()->refunds.createRefund(user,b,r));r.setAmount(new BigDecimal("6"));status(409,()->refunds.createRefund(user,a,r));amount("65",money(bank));
    }
    @Test void requestKeysAreScopedToUser() {
        UUID key=UUID.randomUUID();var a=payment(TransactionType.INCOME,"1",null,bank);a.setClientRequestId(key);
        var b=payment(TransactionType.INCOME,"1",null,foreignAccount);b.setClientRequestId(key);
        assertNotEquals(transactions.createTransaction(user,a),transactions.createTransaction(other,b));amount("101",money(bank));amount("101",money(foreignAccount));
    }
    @Test void archivedAccountCannotReceiveOrSpend() {
        tx.executeWithoutResult(s->{Account a=em.find(Account.class,bank);a.setArchived(true);});
        status(409,()->expense("10"));status(409,()->transactions.createTransaction(user,payment(TransactionType.INCOME,"1",null,bank)));amount("100",money(bank));
    }
    @Test void balanceOverflowReturnsConflictAndRollsBackTransfer() {
        tx.executeWithoutResult(s->em.find(Account.class,wallet).setBalance(new BigDecimal("99999999999999999.99")));
        status(409,()->transactions.createTransaction(user,payment(TransactionType.TRANSFER,"1",bank,wallet)));amount("100",money(bank));amount("99999999999999999.99",money(wallet));assertTrue(transactions.getUserTransactions(user).isEmpty());
    }
    @Test void concurrentExpenseVoidAndSettlementHaveOneWinner() throws Exception {
        var e=shared("100");var result=race(()->{expenses.voidExpense(user,group,e.id());return "void";},()->settlements.createSettlement(user,group,settlement(UUID.randomUUID(),"50",null)).id());
        assertEquals(1,result.stream().filter(x->Objects.equals(x,409)).count());
        amount("0",balances.getGroupBalances(user,group).balances().stream().map(GroupBalanceResponse.ParticipantBalance::netBalance).reduce(BigDecimal.ZERO,BigDecimal::add));
    }
    @Test void concurrentDuplicateReferencesConfirmOnlyOnce() throws Exception {
        Long a=capture("10","SAME"), b=capture("10","SAME");
        var result=race(()->reviews.review(user,confirm(a,true)).id(),()->reviews.review(user,confirm(b,true)).id());
        assertEquals(1,result.stream().filter(x->Objects.equals(x,409)).count());amount("90",money(bank));
    }
    @Test void crossUserCategoryIsRejectedWithoutBalanceChange() {
        Long category=tx.execute(s->{Category c=new Category();c.setUser(em.getReference(User.class,other));c.setName("Foreign");c.setType(TransactionType.EXPENSE);em.persist(c);return c.getId();});
        var r=payment(TransactionType.EXPENSE,"5",bank,null);r.setCategoryId(category);status(404,()->transactions.createTransaction(user,r));amount("100",money(bank));
    }
    @Test void financialEditMovesExactBalancesAndRejectsStaleOrForeignChanges() {
        Long id=expense("10"); amount("90",money(bank)); amount("20",money(wallet));
        var edit=new UpdateFinancialTransactionRequest(0L,new BigDecimal("15"),wallet,null,
                "Edited purchase",null,null,null);
        transactions.updateFinancial(user,id,edit);
        amount("100",money(bank));amount("5",money(wallet));
        var response=transactions.getTransactionById(user,id);
        amount("15",response.getAmount());assertEquals(wallet,response.getSourceAccountId());
        assertEquals(1,response.getRevision());
        status(409,()->transactions.updateFinancial(user,id,edit));
        status(404,()->transactions.updateFinancial(other,id,edit));
        amount("100",money(bank));amount("5",money(wallet));
        var invalid=new UpdateFinancialTransactionRequest(1L,new BigDecimal("30"),wallet,null,
                "Too much",null,null,null);
        status(409,()->transactions.updateFinancial(user,id,invalid));
        amount("5",money(wallet));
    }

    @Test void financialEditReplayReturnsOnceAndRejectsChangedPayloadOrOtherDevice() {
        Long id=expense("10");UUID operation=UUID.randomUUID();
        var edit=new UpdateFinancialTransactionRequest(0L,new BigDecimal("15"),bank,null,
                "Revised purchase",null,null,null,operation);
        transactions.updateFinancial(user,id,edit);amount("85",money(bank));
        transactions.updateFinancial(user,id,edit);amount("85",money(bank));
        assertEquals(1,transactions.getTransactionById(user,id).getRevision());
        status(409,()->transactions.updateFinancial(user,id,new UpdateFinancialTransactionRequest(
                0L,new BigDecimal("20"),bank,null,"Revised purchase",null,null,null,operation)));
        status(409,()->transactions.updateFinancial(user,id,new UpdateFinancialTransactionRequest(
                0L,new BigDecimal("15"),bank,null,"Other device",null,null,null,UUID.randomUUID())));
        status(404,()->transactions.updateFinancial(other,id,edit));
        amount("85",money(bank));
        var later=new com.pennypilot.dto.UpdateTransactionRequest();
        later.setDescription("Changed after the replay");later.setExpectedRevision(1L);
        transactions.updateTransaction(user,id,later);
        status(409,()->transactions.updateFinancial(user,id,edit));
        amount("85",money(bank));
    }

    @Test void linkedRefundBlocksFinancialEditWithoutChangingBalances() {
        Long id=expense("10");refunds.createRefund(user,id,refund("2"));
        BigDecimal before=money(bank);
        var edit=new UpdateFinancialTransactionRequest(0L,new BigDecimal("12"),bank,null,
                "Linked purchase",null,null,null);
        status(409,()->transactions.updateFinancial(user,id,edit));
        amount(before.toPlainString(),money(bank));
    }

    @Test void trashAndRestoreChangeBalancesOnceAndKeepReplaySafe() {
        Long id=expense("10");UUID deleteKey=UUID.randomUUID();
        var remove=new TransactionMutationRequest(0L,deleteKey);
        transactions.trash(user,id,remove);amount("100",money(bank));
        assertTrue(transactions.getUserTransactions(user).isEmpty());
        status(404,()->transactions.getTransactionById(user,id));
        var trash=transactions.getTrash(user);assertEquals(1,trash.size());
        assertEquals(1,trash.getFirst().revision());
        transactions.trash(user,id,remove);amount("100",money(bank));
        status(409,()->transactions.trash(user,id,new TransactionMutationRequest(0L,UUID.randomUUID())));
        status(404,()->transactions.trash(other,id,remove));
        var restore=new TransactionMutationRequest(1L,UUID.randomUUID());
        transactions.restore(user,id,restore);amount("90",money(bank));
        transactions.restore(user,id,restore);amount("90",money(bank));
        assertEquals(1,transactions.getUserTransactions(user).size());
        assertTrue(transactions.getTrash(user).isEmpty());
    }

    @Test void linkedAndOverdrawnRecordsCannotEnterTrash() {
        Long linked=expense("10");refunds.createRefund(user,linked,refund("2"));
        status(409,()->transactions.trash(user,linked,new TransactionMutationRequest(0L,UUID.randomUUID())));
        Long income=transactions.createTransaction(user,payment(TransactionType.INCOME,"20",null,bank));
        transactions.createTransaction(user,payment(TransactionType.EXPENSE,"105",bank,null));
        status(409,()->transactions.trash(user,income,new TransactionMutationRequest(0L,UUID.randomUUID())));
        assertEquals(3,transactions.getUserTransactions(user).size());
    }

    @Test void concurrentFinancialEditsApplyOneRevision() throws Exception {
        Long id=expense("10");
        var a=new UpdateFinancialTransactionRequest(0L,new BigDecimal("15"),bank,null,"A",null,null,null);
        var b=new UpdateFinancialTransactionRequest(0L,new BigDecimal("20"),bank,null,"B",null,null,null);
        var outcomes=race(()->{transactions.updateFinancial(user,id,a);return "saved";},
                ()->{transactions.updateFinancial(user,id,b);return "saved";});
        assertEquals(1,outcomes.stream().filter(x->Objects.equals(x,"saved")).count());
        assertEquals(1,outcomes.stream().filter(x->Objects.equals(x,409)).count());
        assertEquals(1,transactions.getTransactionById(user,id).getRevision());
        assertTrue(money(bank).compareTo(new BigDecimal("85"))==0 ||
                money(bank).compareTo(new BigDecimal("80"))==0);
    }

    @Test void transferTrashRestoreAndThirtyDayExpiry() {
        Long transfer=transactions.createTransaction(user,payment(TransactionType.TRANSFER,"10",bank,wallet));
        amount("90",money(bank));amount("30",money(wallet));
        transactions.trash(user,transfer,new TransactionMutationRequest(0L,UUID.randomUUID()));
        amount("100",money(bank));amount("20",money(wallet));
        transactions.restore(user,transfer,new TransactionMutationRequest(1L,UUID.randomUUID()));
        amount("90",money(bank));amount("30",money(wallet));
        Long old=expense("5");
        transactions.trash(user,old,new TransactionMutationRequest(0L,UUID.randomUUID()));
        tx.executeWithoutResult(x->em.createNativeQuery("UPDATE transactions SET deleted_at=:date WHERE id=:id")
                .setParameter("date",Instant.now().minus(java.time.Duration.ofDays(31)))
                .setParameter("id",old).executeUpdate());
        status(410,()->transactions.restore(user,old,new TransactionMutationRequest(1L,UUID.randomUUID())));
        transactions.purgeExpiredTrash();
        status(404,()->transactions.restore(user,old,new TransactionMutationRequest(1L,UUID.randomUUID())));
        amount("90",money(bank));amount("30",money(wallet));
    }

    @Test void laterRefundCorrectsPurchaseBudgetAndAllDependentRollover() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var previous=month.minusMonths(1);Long category=expenseCategory();
        tx.executeWithoutResult(s->em.find(Account.class,bank).setBalance(new BigDecimal("5000")));
        Long earlier=budget(category,previous,"3000",RolloverMode.NONE,null,null);
        budget(category,month,"3000",RolloverMode.FULL,null,null);
        var purchase=payment(TransactionType.EXPENSE,"1404",bank,null);purchase.setCategoryId(category);
        purchase.setOccurredAt(previous.atDay(15).atTime(12,0).atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant());
        Long id=transactions.createTransaction(user,purchase);
        var before=budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue()).getFirst();
        assertEquals("1596.00",before.getExactCarryIn());assertEquals("4596.00",before.getExactEffectiveLimit());
        var edit=new UpdateBudgetRequest();edit.setLimitAmount(new BigDecimal("4000"));
        budgets.updateBudget(user,earlier,edit);
        assertEquals("5596.00",budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue())
                .getFirst().getExactEffectiveLimit());
        refunds.createRefund(user,id,refund("1190"));
        var old=budgets.getMonthlyBudgets(user,previous.getYear(),previous.getMonthValue()).getFirst();
        assertEquals("214.00",old.getExactSpent());assertEquals("1190.00",old.getExactRefunded());
        var now=budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue()).getFirst();
        assertEquals("3786.00",now.getExactCarryIn());assertEquals("6786.00",now.getExactEffectiveLimit());
        var report=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("1190.00",report.refunds());
    }

    @Test void fullRolloverKeepsNegativeEffectiveAllowanceAndCustomPeriodsDoNotOverlap() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var previous=month.minusMonths(1);Long category=expenseCategory();
        tx.executeWithoutResult(s->em.find(Account.class,bank).setBalance(new BigDecimal("10000")));
        budget(category,previous,"3000",RolloverMode.NONE,null,null);
        budget(category,month,"3000",RolloverMode.FULL,null,null);
        var purchase=payment(TransactionType.EXPENSE,"7000",bank,null);purchase.setCategoryId(category);
        purchase.setOccurredAt(previous.atDay(15).atTime(12,0).atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant());
        transactions.createTransaction(user,purchase);
        var full=budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue()).getFirst();
        assertEquals("-4000.00",full.getExactCarryIn());assertEquals("-1000.00",full.getExactEffectiveLimit());
        var update=new UpdateBudgetRequest();update.setLimitAmount(new BigDecimal("3000"));
        update.setRolloverMode(RolloverMode.POSITIVE_ONLY);
        budgets.updateBudget(user,full.getId(),update);
        assertEquals("3000.00",budgets.getMonthlyBudgets(user,month.getYear(),month.getMonthValue())
                .getFirst().getExactEffectiveLimit());
        var old=month.minusMonths(3);
        budget(category,old,"100",RolloverMode.NONE,old.atDay(10),old.plusMonths(1).atDay(9));
        status(409,()->budget(category,old.plusMonths(1),"100",RolloverMode.NONE,null,null));
    }

    @Test void customBudgetUsesLocalInclusiveDatesAndProjectionIncludesPlans() {
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var old=month.minusMonths(3);Long category=expenseCategory();
        budget(category,old,"100",RolloverMode.NONE,old.atDay(10),old.plusMonths(1).atDay(9));
        for(var date:List.of(old.atDay(9),old.atDay(10),old.plusMonths(1).atDay(9),
                old.plusMonths(1).atDay(10))) {
            var purchase=payment(TransactionType.EXPENSE,"1",bank,null);purchase.setCategoryId(category);
            purchase.setOccurredAt(date.atTime(12,0).atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant());
            transactions.createTransaction(user,purchase);
        }
        var historic=budgets.getMonthlyBudgets(user,old.getYear(),old.getMonthValue()).getFirst();
        assertEquals("2.00",historic.getExactSpent());assertEquals("2.00",historic.getExactProjected());
        var future=month.plusMonths(1);
        Long current=budget(category,future,"300",RolloverMode.NONE,null,null);
        var update=new UpdateBudgetRequest();update.setLimitAmount(new BigDecimal("300"));
        update.setPlannedAmount(new BigDecimal("100"));budgets.updateBudget(user,current,update);
        var forecast=budgets.getMonthlyBudgets(user,future.getYear(),future.getMonthValue()).getFirst();
        assertEquals("100.00",forecast.getExactPlanned());assertEquals("100.00",forecast.getExactProjected());
        assertTrue(new BigDecimal(forecast.getExactDailyAllowance()).signum()>=0);
    }

}
