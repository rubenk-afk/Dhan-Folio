package com.pennypilot;

import com.pennypilot.dto.CreateTransactionRequest;
import com.pennypilot.entity.*;
import com.pennypilot.repository.AccountRepository;
import com.pennypilot.service.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class FxTransferTests extends MySqlIntegrationTest {
    @Autowired FxTransferService fx;
    @Autowired DashboardService dashboard;
    @Autowired TransactionService transactions;
    @Autowired LoanGoalService loans;
    @Autowired AnalyticsService analytics;
    @Autowired AccountRepository accounts;
    @Autowired EntityManager em;
    @Autowired JdbcClient jdbc;
    @Autowired PlatformTransactionManager tm;
    long user,other,inr,usd,foreign;
    @BeforeEach void setup(){new TransactionTemplate(tm).executeWithoutResult(s->{
        User u=new User("FX",UUID.randomUUID()+"@example.invalid","test-only");em.persist(u);user=u.getId();
        User v=new User("Other",UUID.randomUUID()+"@example.invalid","test-only");em.persist(v);other=v.getId();
        inr=account(u,"INR","1000");usd=account(u,"USD","10");foreign=account(v,"USD","10");
    });}
    long account(User u,String currency,String balance){Account a=new Account();a.setUser(u);a.setName(currency);a.setType(AccountType.BANK);
        a.setCurrency(currency);a.setBalance(new BigDecimal(balance));em.persist(a);return a.getId();}
    void amount(String expected,BigDecimal value){assertEquals(0,new BigDecimal(expected).compareTo(value));}
    void status(int code,Runnable run){assertEquals(code,assertThrows(ResponseStatusException.class,run::run).getStatusCode().value());}
    @Test void manualRateFeeAndReplayMoveBothBalancesOnceWithoutValuingMixedTotal(){
        UUID key=UUID.randomUUID();var req=new FxTransferService.Request(key,inr,usd,new BigDecimal("200"),
                new BigDecimal("2.40"),new BigDecimal("0.012"),new BigDecimal("3.50"));
        long id=fx.create(user,req);assertEquals(id,fx.create(user,req));
        amount("796.50",accounts.findById(inr).orElseThrow().getBalance());
        amount("12.40",accounts.findById(usd).orElseThrow().getBalance());
        assertNull(dashboard.load(user).total());
        var history=fx.history(user).getFirst();assertEquals("MANUAL",history.rateSource());
        assertEquals("0.012000000000",history.rate());
        status(409,()->fx.create(user,new FxTransferService.Request(key,inr,usd,new BigDecimal("201"),
                new BigDecimal("2.41"),new BigDecimal("0.012"),new BigDecimal("3.50"))));
        status(404,()->fx.create(user,new FxTransferService.Request(UUID.randomUUID(),inr,foreign,
                new BigDecimal("100"),new BigDecimal("1"),new BigDecimal("0.01"),BigDecimal.ZERO)));
        var month=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var report=analytics.report(user,month.getYear(),month.getMonthValue());
        assertEquals("0.00",report.income());assertEquals("0.00",report.grossSpending());
        assertEquals("3.50",fx.monthlyFees(user,month.getYear(),month.getMonthValue()).getFirst().amount());
        assertEquals("INR",fx.monthlyFees(user,month.getYear(),month.getMonthValue()).getFirst().currency());
        assertTrue(fx.monthlyFees(other,month.getYear(),month.getMonthValue()).isEmpty());
        status(400,()->fx.monthlyFees(user,month.getYear(),13));
    }
    @Test void wrongRateAndForeignOrdinaryEntriesAndLoansFailClosed(){
        status(400,()->fx.create(user,new FxTransferService.Request(UUID.randomUUID(),inr,usd,
                new BigDecimal("100"),new BigDecimal("2"),new BigDecimal("0.01"),BigDecimal.ZERO)));
        CreateTransactionRequest expense=new CreateTransactionRequest();expense.setType(TransactionType.EXPENSE);
        expense.setAmount(new BigDecimal("1"));expense.setSourceAccountId(usd);
        status(409,()->transactions.createTransaction(user,expense));
        status(409,()->loans.open(user,new LoanGoalService.OpenLoan(UUID.randomUUID(),usd,"LENT","Friend",new BigDecimal("1"))));
        amount("10",accounts.findById(usd).orElseThrow().getBalance());
    }
    @Test void feeSummaryUsesKolkataMonthBoundaryWithoutMixingCurrencies(){
        long transfer=fx.create(user,new FxTransferService.Request(UUID.randomUUID(),inr,usd,
                new BigDecimal("100"),new BigDecimal("1"),new BigDecimal("0.01"),new BigDecimal("2.00")));
        var current=java.time.YearMonth.now(java.time.ZoneId.of("Asia/Kolkata"));
        var previous=current.minusMonths(1);
        var justBefore=current.atDay(1).atStartOfDay(java.time.ZoneId.of("Asia/Kolkata")).toInstant().minusSeconds(1);
        jdbc.sql("UPDATE fx_transfers SET created_at=:date WHERE id=:id")
                .param("date",java.time.LocalDateTime.ofInstant(justBefore,java.time.ZoneOffset.UTC))
                .param("id",transfer).update();
        assertTrue(fx.monthlyFees(user,current.getYear(),current.getMonthValue()).isEmpty());
        assertEquals("2.00",fx.monthlyFees(user,previous.getYear(),previous.getMonthValue()).getFirst().amount());
        assertTrue(fx.monthlyFees(other,previous.getYear(),previous.getMonthValue()).isEmpty());
    }
}
