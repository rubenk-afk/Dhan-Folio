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
        a.setBalance(new BigDecimal(balance));em.persist(a);return a.getId();
    }
    void amount(String expected,BigDecimal actual){assertEquals(0,new BigDecimal(expected).compareTo(actual));}
    BigDecimal balance(long id){return accounts.findById(id).orElseThrow().getBalance();}
    void status(int expected,Runnable action){var error=assertThrows(ResponseStatusException.class,action::run);assertEquals(expected,error.getStatusCode().value());}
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
