package com.pennypilot;

import com.pennypilot.dto.CreateTransactionRequest;
import com.pennypilot.entity.*;
import com.pennypilot.repository.AccountRepository;
import com.pennypilot.service.AnalyticsService;
import com.pennypilot.service.LoanGoalService;
import com.pennypilot.service.TransactionService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class LoanGoalTests extends MySqlIntegrationTest {
    @Autowired LoanGoalService service;
    @Autowired TransactionService transactions;
    @Autowired AnalyticsService analytics;
    @Autowired AccountRepository accounts;
    @Autowired EntityManager em;
    @Autowired JdbcClient jdbc;
    @Autowired PlatformTransactionManager tm;
    long user,other,bank,savings,foreign;
    @BeforeEach void setup() {
        new TransactionTemplate(tm).executeWithoutResult(s->{
            User a=new User("Loan owner",UUID.randomUUID()+"@example.invalid","test-only");em.persist(a);user=a.getId();
            User b=new User("Other",UUID.randomUUID()+"@example.invalid","test-only");em.persist(b);other=b.getId();
            bank=account(a,"1000");savings=account(a,"100");foreign=account(b,"1000");
        });
    }
    long account(User user,String balance) {
        Account a=new Account();a.setUser(user);a.setName("Demo account");a.setType(AccountType.BANK);
        a.setBalance(new BigDecimal(balance));a.setOpeningBalance(new BigDecimal(balance));
        a.setCreatedAt(java.time.Instant.now());em.persist(a);return a.getId();
    }
    void amount(String expected,BigDecimal actual){assertEquals(0,new BigDecimal(expected).compareTo(actual));}
    BigDecimal balance(long id){return accounts.findById(id).orElseThrow().getBalance();}
    void status(int expected,Runnable action){var error=assertThrows(ResponseStatusException.class,action::run);assertEquals(expected,error.getStatusCode().value());}
    @Test void openingCorrectionWithLaterEventsKeepsHistoryAndMovesOnlyDifference(){
        long id=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"LENT","Fictional friend",new BigDecimal("100")));
        service.repay(user,id,new LoanGoalService.RepayLoan(UUID.randomUUID(),savings,new BigDecimal("30")));
        service.interest(user,id,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("5")));
        long reviewedEvent=service.events(user,id).getLast().id();
        var correction=new LoanGoalService.CorrectOpening(UUID.randomUUID(),reviewedEvent,new BigDecimal("100"),new BigDecimal("120"));
        status(404,()->service.correctOpening(other,id,correction));
        service.correctOpening(user,id,correction);service.correctOpening(user,id,correction);
        amount("885",balance(bank));amount("130",balance(savings));
        var loan=service.loans(user).getFirst();amount("120",loan.principal());amount("90",loan.outstanding());
        assertEquals("ADJUST",service.events(user,id).getLast().kind());
        status(409,()->service.correctOpening(user,id,new LoanGoalService.CorrectOpening(UUID.randomUUID(),
                reviewedEvent,new BigDecimal("100"),new BigDecimal("130"))));
        status(409,()->service.correctOpening(user,id,new LoanGoalService.CorrectOpening(UUID.randomUUID(),
                service.events(user,id).getLast().id(),new BigDecimal("120"),new BigDecimal("20"))));
        assertEquals(4,service.events(user,id).size());amount("885",balance(bank));
    }
    @Test void borrowedOpeningCorrectionChecksCashAndPeakRepayments(){
        long id=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),savings,"BORROWED","Fictional lender",new BigDecimal("100")));
        service.repay(user,id,new LoanGoalService.RepayLoan(UUID.randomUUID(),savings,new BigDecimal("80")));
        long reviewedEvent=service.events(user,id).getLast().id();
        status(409,()->service.correctOpening(user,id,new LoanGoalService.CorrectOpening(UUID.randomUUID(),
                reviewedEvent,new BigDecimal("100"),new BigDecimal("70"))));
        service.correctOpening(user,id,new LoanGoalService.CorrectOpening(UUID.randomUUID(),
                reviewedEvent,new BigDecimal("100"),new BigDecimal("90")));
        amount("110",balance(savings));amount("10",service.loans(user).getFirst().outstanding());
    }
    @Test void laterInterestInvalidatesAnOlderOpeningReviewEvenWhenPrincipalIsUnchanged(){
        long id=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"LENT","Fictional friend",new BigDecimal("100")));
        long reviewedEvent=service.events(user,id).getLast().id();
        service.interest(user,id,new LoanGoalService.RepayLoan(UUID.randomUUID(),savings,new BigDecimal("1")));
        status(409,()->service.correctOpening(user,id,new LoanGoalService.CorrectOpening(UUID.randomUUID(),
                reviewedEvent,new BigDecimal("100"),new BigDecimal("120"))));
        amount("900",balance(bank));amount("101",balance(savings));
        amount("100",service.loans(user).getFirst().principal());
    }
    @Test void lendingAndRepaymentAreAtomicIdempotentAndNotIncomeOrSpending() {
        UUID key=UUID.randomUUID();var open=new LoanGoalService.OpenLoan(key,bank,"LENT","Friend",new BigDecimal("300"));
        long id=service.open(user,open);assertEquals(id,service.open(user,open));amount("700",balance(bank));
        status(409,()->service.open(user,new LoanGoalService.OpenLoan(key,bank,"LENT","Friend",new BigDecimal("301"))));
        UUID repayKey=UUID.randomUUID();var repay=new LoanGoalService.RepayLoan(repayKey,savings,new BigDecimal("125"));
        service.repay(user,id,repay);service.repay(user,id,repay);amount("225",balance(savings));
        amount("175",service.loans(user).getFirst().outstanding());
        assertEquals(2,service.events(user,id).size());
        status(409,()->service.repay(user,id,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("176"))));
        status(404,()->service.repay(other,id,new LoanGoalService.RepayLoan(UUID.randomUUID(),foreign,new BigDecimal("1"))));
        var month=YearMonth.now(ZoneId.of("Asia/Kolkata"));
        var report=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("0.00",report.income());assertEquals("0.00",report.grossSpending());
    }
    @Test void openingCancellationIsReviewedIdempotentAndKeepsHistory() {
        long loan=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"LENT","Fictional friend",new BigDecimal("40")));
        long opening=service.events(user,loan).getFirst().id();amount("960",balance(bank));
        status(404,()->service.cancelOpening(other,loan,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        UUID key=UUID.randomUUID();var request=new LoanGoalService.ReverseLoanEvent(key);
        service.cancelOpening(user,loan,request);service.cancelOpening(user,loan,request);
        amount("1000",balance(bank));
        assertTrue(service.loans(user).getFirst().cancelled());
        amount("0",service.loans(user).getFirst().outstanding());
        var history=service.events(user,loan);assertEquals(2,history.size());
        assertEquals("REVERSAL",history.getLast().kind());assertEquals(opening,history.getLast().reversesEventId());
        status(409,()->service.cancelOpening(user,loan,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        status(409,()->service.repay(user,loan,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("1"))));
        status(409,()->service.interest(user,loan,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("1"))));
        var month=YearMonth.now(ZoneId.of("Asia/Kolkata"));
        var report=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("0.00",report.income());assertEquals("0.00",report.grossSpending());
    }
    @Test void openingCancellationRejectsLaterEventsAndInsufficientCash() {
        long lent=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"LENT","Friend",new BigDecimal("100")));
        service.interest(user,lent,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("5")));
        status(409,()->service.cancelOpening(user,lent,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        long borrowed=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),savings,"BORROWED","Lender",new BigDecimal("80")));
        transactions.createTransaction(user,expense(savings,"150"));
        amount("30",balance(savings));
        status(409,()->service.cancelOpening(user,borrowed,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        amount("30",balance(savings));assertEquals(1,service.events(user,borrowed).size());
        transactions.createTransaction(user,income(savings,"50"));
        service.cancelOpening(user,borrowed,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID()));
        amount("0",balance(savings));assertTrue(service.loans(user).stream().filter(l->l.id()==borrowed).findFirst().orElseThrow().cancelled());
    }
    @Test void borrowingRequiresBalanceForRepaymentAndRejectsOtherUsersAccount() {
        status(404,()->service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),foreign,"BORROWED","Lender",new BigDecimal("10"))));
        long id=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"BORROWED","Lender",new BigDecimal("200")));
        amount("1200",balance(bank));
        status(409,()->service.repay(user,id,new LoanGoalService.RepayLoan(UUID.randomUUID(),savings,new BigDecimal("150"))));
        amount("200",service.loans(user).getFirst().outstanding());amount("100",balance(savings));
        service.repay(user,id,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("200")));
        amount("0",service.loans(user).getFirst().outstanding());amount("1000",balance(bank));
    }
    @Test void interestMovesCashOnceButNeverChangesPrincipal() {
        long lent=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"LENT","Friend",new BigDecimal("200")));
        long borrowed=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"BORROWED","Lender",new BigDecimal("100")));
        UUID receivedKey=UUID.randomUUID();
        var received=new LoanGoalService.RepayLoan(receivedKey,savings,new BigDecimal("12.50"));
        service.interest(user,lent,received);service.interest(user,lent,received);
        amount("112.50",balance(savings));
        status(409,()->service.interest(user,lent,new LoanGoalService.RepayLoan(receivedKey,savings,new BigDecimal("12.51"))));
        status(409,()->service.repay(user,lent,received));
        status(404,()->service.interest(other,lent,new LoanGoalService.RepayLoan(UUID.randomUUID(),foreign,new BigDecimal("1"))));
        status(404,()->service.interest(user,lent,new LoanGoalService.RepayLoan(UUID.randomUUID(),foreign,new BigDecimal("1"))));
        status(409,()->service.interest(user,borrowed,new LoanGoalService.RepayLoan(UUID.randomUUID(),savings,new BigDecimal("113"))));
        service.interest(user,borrowed,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("7.25")));
        amount("892.75",balance(bank));
        amount("200",service.loans(user).stream().filter(l->l.id()==lent).findFirst().orElseThrow().outstanding());
        amount("100",service.loans(user).stream().filter(l->l.id()==borrowed).findFirst().orElseThrow().outstanding());
        assertEquals(2,service.events(user,lent).size());
        var month=YearMonth.now(ZoneId.of("Asia/Kolkata"));
        var report=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("12.50",report.income());assertEquals("7.25",report.grossSpending());
        assertEquals("12.50",report.loanInterest().received());assertEquals("7.25",report.loanInterest().paid());
        assertEquals("7.25",report.personalCost().net());
    }
    @Test void latestRepaymentReversalRestoresPrincipalOnceAndBlocksStaleOrForeignRequests(){
        long loan=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"LENT","Friend",new BigDecimal("100")));
        service.repay(user,loan,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("40")));
        long repayment=service.events(user,loan).getLast().id();
        status(404,()->service.reverse(other,loan,repayment,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        UUID key=UUID.randomUUID();var request=new LoanGoalService.ReverseLoanEvent(key);
        service.reverse(user,loan,repayment,request);service.reverse(user,loan,repayment,request);
        amount("900",balance(bank));amount("100",service.loans(user).getFirst().outstanding());
        var history=service.events(user,loan);assertEquals(3,history.size());
        assertEquals("REVERSAL",history.getLast().kind());assertEquals(repayment,history.getLast().reversesEventId());
        status(409,()->service.reverse(user,loan,repayment,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        status(409,()->service.reverse(user,loan,history.getFirst().id(),new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        long different=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"BORROWED","Lender",new BigDecimal("5")));
        status(409,()->service.reverse(user,different,service.events(user,different).getFirst().id(),request));
    }
    @Test void olderRepaymentAndInterestReversalsKeepLaterEntriesAndCashHistory() {
        long loan=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"LENT","Friend",new BigDecimal("100")));
        service.repay(user,loan,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("30")));
        long first=service.events(user,loan).getLast().id();
        service.repay(user,loan,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("20")));
        long second=service.events(user,loan).getLast().id();
        service.interest(user,loan,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("5")));
        long interest=service.events(user,loan).getLast().id();
        amount("955",balance(bank));amount("50",service.loans(user).getFirst().outstanding());
        UUID key=UUID.randomUUID();
        service.reverse(user,loan,first,new LoanGoalService.ReverseLoanEvent(key));
        service.reverse(user,loan,first,new LoanGoalService.ReverseLoanEvent(key));
        amount("925",balance(bank));amount("80",service.loans(user).getFirst().outstanding());
        status(409,()->service.reverse(user,loan,first,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        status(404,()->service.reverse(other,loan,second,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        service.reverse(user,loan,interest,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID()));
        amount("920",balance(bank));amount("80",service.loans(user).getFirst().outstanding());
        assertEquals(6,service.events(user,loan).size());
        assertEquals(second,service.events(user,loan).get(2).id());
        var month=YearMonth.now(ZoneId.of("Asia/Kolkata"));
        assertEquals("0.00",analytics.report(user,month.getYear(),month.getMonthValue()).loanInterest().received());
    }
    @Test void interestReversalCorrectsReportAndRejectsInsufficientBalance(){
        long lent=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"LENT","Friend",new BigDecimal("50")));
        service.interest(user,lent,new LoanGoalService.RepayLoan(UUID.randomUUID(),savings,new BigDecimal("15")));
        long receipt=service.events(user,lent).getLast().id();
        transactions.createTransaction(user,expense(savings,"110"));
        amount("5",balance(savings));
        status(409,()->service.reverse(user,lent,receipt,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID())));
        amount("5",balance(savings));assertEquals(2,service.events(user,lent).size());
        transactions.createTransaction(user,income(savings,"10"));
        service.reverse(user,lent,receipt,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID()));
        amount("0",balance(savings));amount("50",service.loans(user).getFirst().outstanding());
        var month=YearMonth.now(ZoneId.of("Asia/Kolkata"));var report=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("0.00",report.loanInterest().received());
        assertEquals("10.00",report.income());
    }
    @Test void crossMonthInterestReversalAppearsInCorrectionMonthWithoutRewritingHistory(){
        long loan=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"LENT","Friend",new BigDecimal("10")));
        service.interest(user,loan,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("3")));
        long interest=service.events(user,loan).getLast().id();
        var previous=YearMonth.now(ZoneId.of("Asia/Kolkata")).minusMonths(1);
        var past=previous.atDay(15).atStartOfDay();
        jdbc.sql("UPDATE loans SET created_at=:past WHERE id=:loan").param("past",past).param("loan",loan).update();
        jdbc.sql("UPDATE loan_events SET created_at=:past WHERE loan_id=:loan")
                .param("past",past).param("loan",loan).update();
        service.reverse(user,loan,interest,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID()));
        var earlier=analytics.report(user,previous.getYear(),previous.getMonthValue());
        var currentMonth=previous.plusMonths(1);
        var current=analytics.report(user,currentMonth.getYear(),currentMonth.getMonthValue());
        assertEquals("3.00",earlier.loanInterest().received());
        assertEquals("-3.00",current.loanInterest().received());
        assertEquals("-3.00",current.income());
        amount("990",balance(bank));amount("10",service.loans(user).getFirst().outstanding());
    }
    @Test void borrowedRepaymentReversalCreditsAccountAndRestoresDebt(){
        long loan=service.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),bank,"BORROWED","Lender",new BigDecimal("80")));
        service.repay(user,loan,new LoanGoalService.RepayLoan(UUID.randomUUID(),bank,new BigDecimal("30")));
        amount("1050",balance(bank));amount("50",service.loans(user).getFirst().outstanding());
        long repayment=service.events(user,loan).getLast().id();
        service.reverse(user,loan,repayment,new LoanGoalService.ReverseLoanEvent(UUID.randomUUID()));
        amount("1080",balance(bank));amount("80",service.loans(user).getFirst().outstanding());
        var month=YearMonth.now(ZoneId.of("Asia/Kolkata"));
        assertEquals("0.00",analytics.report(user,month.getYear(),month.getMonthValue()).grossSpending());
    }
    private CreateTransactionRequest expense(long account,String value){
        CreateTransactionRequest request=new CreateTransactionRequest();request.setType(TransactionType.EXPENSE);
        request.setAmount(new BigDecimal(value));request.setSourceAccountId(account);return request;
    }
    private CreateTransactionRequest income(long account,String value){
        CreateTransactionRequest request=new CreateTransactionRequest();request.setType(TransactionType.INCOME);
        request.setAmount(new BigDecimal(value));request.setDestinationAccountId(account);return request;
    }
    @Test void goalProgressReadsOneAccountAndTransferDoesNotCreateMoney() {
        long goal=service.saveGoal(user,null,new LoanGoalService.SaveGoal(savings,"Emergency",new BigDecimal("500")));
        status(409,()->service.saveGoal(user,null,new LoanGoalService.SaveGoal(savings,"Duplicate",new BigDecimal("900"))));
        status(404,()->service.saveGoal(other,null,new LoanGoalService.SaveGoal(savings,"Foreign",new BigDecimal("500"))));
        CreateTransactionRequest transfer=new CreateTransactionRequest();transfer.setType(TransactionType.TRANSFER);
        transfer.setAmount(new BigDecimal("150"));transfer.setSourceAccountId(bank);transfer.setDestinationAccountId(savings);
        transactions.createTransaction(user,transfer);
        var progress=service.goals(user).getFirst();amount("250",progress.progress());
        amount("850",balance(bank));amount("250",balance(savings));
        service.saveGoal(user,goal,new LoanGoalService.SaveGoal(savings,"Emergency",new BigDecimal("200")));
        amount("200",service.goals(user).getFirst().progress());
        service.archiveGoal(user,goal,true);service.archiveGoal(user,goal,false);
        assertEquals(0,service.goals(other).size());
    }
}
