package com.pennypilot;

import com.pennypilot.entity.*;
import com.pennypilot.service.RecurringService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class RecurringPlanEditTests extends MySqlIntegrationTest {
    @Autowired RecurringService service;
    @Autowired EntityManager entities;
    @Autowired JdbcClient jdbc;
    @Autowired PlatformTransactionManager manager;
    long owner,other,account,foreign;

    @BeforeEach void setup(){
        new TransactionTemplate(manager).executeWithoutResult(status->{
            User a=new User("Plan owner",UUID.randomUUID()+"@example.invalid","test-only");entities.persist(a);owner=a.getId();
            User b=new User("Other",UUID.randomUUID()+"@example.invalid","test-only");entities.persist(b);other=b.getId();
            account=account(a,"INR");foreign=account(a,"USD");
        });
    }
    long account(User user,String currency){
        Account a=new Account();a.setUser(user);a.setName("Fictional "+currency);a.setType(AccountType.BANK);
        a.setCurrency(currency);a.setBalance(new BigDecimal("100.00"));entities.persist(a);return a.getId();
    }
    void status(int expected,Runnable action){
        var error=assertThrows(ResponseStatusException.class,action::run);
        assertEquals(expected,error.getStatusCode().value());
    }
    RecurringService.Input newPlan(LocalDate date){return new RecurringService.Input(UUID.randomUUID(),"Old bill",
            TransactionType.EXPENSE,new BigDecimal("5.00"),account,null,null,date,"MONTHLY",0,false);}
    RecurringService.EditInput edit(int revision,LocalDate date,long source){return new RecurringService.EditInput(
            revision,"Corrected bill",TransactionType.EXPENSE,new BigDecimal("7.50"),source,null,null,
            date,"WEEKLY",3,false);}

    @Test void pausedUntouchedPlanCanBeCorrectedWithoutPostingAndStaleOrForeignEditsFail(){
        LocalDate tomorrow=LocalDate.now(RecurringService.ZONE).plusDays(1),today=tomorrow.minusDays(1);
        long id=service.create(owner,newPlan(tomorrow)).id();
        assertFalse(service.list(owner).getFirst().editable());
        status(409,()->service.edit(owner,id,edit(0,today,account)));
        service.pause(owner,id,true);
        assertTrue(service.list(owner).getFirst().editable());
        status(404,()->service.edit(other,id,edit(0,today,account)));
        status(409,()->service.edit(owner,id,edit(0,today,foreign)));
        assertEquals("100.00",jdbc.sql("SELECT balance FROM accounts WHERE id=:id").param("id",account)
                .query(BigDecimal.class).single().setScale(2).toPlainString());
        var changed=service.edit(owner,id,edit(0,today,account));
        assertEquals(1,changed.revision());assertEquals(today,changed.nextDate());assertTrue(changed.paused());
        assertTrue(changed.editable());assertEquals("7.50",changed.amount());
        status(409,()->service.edit(owner,id,edit(0,tomorrow,account)));
        assertTrue(service.history(owner,id).isEmpty());
        service.pause(owner,id,false);
        var posted=service.act(owner,id,today,"RECORD");assertNotNull(posted.transactionId());
        assertEquals("92.50",jdbc.sql("SELECT balance FROM accounts WHERE id=:id").param("id",account)
                .query(BigDecimal.class).single().setScale(2).toPlainString());
        service.pause(owner,id,true);
        assertFalse(service.list(owner).getFirst().editable());
        status(409,()->service.edit(owner,id,edit(1,tomorrow,account)));
    }
    @Test void createRejectsForeignCurrencyPlanBeforeItCanAutoPost(){
        var input=new RecurringService.Input(UUID.randomUUID(),"Unsupported foreign bill",TransactionType.EXPENSE,
                new BigDecimal("2.00"),foreign,null,null,LocalDate.now(RecurringService.ZONE),"DAILY",0,true);
        status(409,()->service.create(owner,input));
        assertTrue(service.list(owner).isEmpty());
    }
    @Test void successorPreservesHistoryAndCannotResumeOrDuplicateOldPlan(){
        LocalDate today=LocalDate.now(RecurringService.ZONE),yesterday=today.minusDays(1);
        var original=new RecurringService.Input(UUID.randomUUID(),"Old bill",TransactionType.EXPENSE,
                new BigDecimal("5.00"),account,null,null,yesterday,"DAILY",0,false);
        long old=service.create(owner,original).id();
        service.act(owner,old,yesterday,"SKIP");
        service.pause(owner,old,true);
        var replacement=new RecurringService.Input(UUID.randomUUID(),"New bill",TransactionType.EXPENSE,
                new BigDecimal("7.00"),account,null,null,today,"DAILY",0,true);
        status(404,()->service.succeed(other,old,0,replacement));
        status(409,()->service.succeed(owner,old,1,replacement));
        status(400,()->service.succeed(owner,old,0,new RecurringService.Input(UUID.randomUUID(),"Early",
                TransactionType.EXPENSE,new BigDecimal("7.00"),account,null,null,yesterday,"DAILY",0,false)));
        var next=service.succeed(owner,old,0,replacement);
        assertTrue(next.paused());assertEquals(old,next.replacesPlanId());
        assertEquals(next.id(),service.succeed(owner,old,0,replacement).id());
        status(409,()->service.succeed(owner,old,0,new RecurringService.Input(replacement.clientRequestId(),"Changed replay",
                TransactionType.EXPENSE,new BigDecimal("7.00"),account,null,null,today,"DAILY",0,true)));
        status(409,()->service.succeed(owner,old,0,new RecurringService.Input(UUID.randomUUID(),"Second",
                TransactionType.EXPENSE,new BigDecimal("8.00"),account,null,null,today,"DAILY",0,false)));
        status(409,()->service.pause(owner,old,false));
        assertEquals("100.00",jdbc.sql("SELECT balance FROM accounts WHERE id=:id").param("id",account)
                .query(BigDecimal.class).single().setScale(2).toPlainString());
        assertEquals("SKIP",service.history(owner,old).getFirst().action());
        service.pause(owner,next.id(),false);
        var recorded=service.act(owner,next.id(),today,"RECORD");
        assertNotNull(recorded.transactionId());
        assertEquals(recorded.transactionId(),service.act(owner,next.id(),today,"RECORD").transactionId());
        assertEquals("93.00",jdbc.sql("SELECT balance FROM accounts WHERE id=:id").param("id",account)
                .query(BigDecimal.class).single().setScale(2).toPlainString());
    }
}
