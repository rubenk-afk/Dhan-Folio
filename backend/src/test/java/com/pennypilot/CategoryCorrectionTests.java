package com.pennypilot;

import com.pennypilot.dto.*;
import com.pennypilot.entity.*;
import com.pennypilot.service.TransactionService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class CategoryCorrectionTests extends MySqlIntegrationTest {
    @Autowired EntityManager entities;
    @Autowired TransactionService transactions;
    @Autowired JdbcClient jdbc;
    @Autowired PlatformTransactionManager manager;

    @Test void categoryCorrectionChecksRevisionAndOwnerWithoutMovingCash() {
        long[] ids=new long[5];
        new TransactionTemplate(manager).executeWithoutResult(status->{
            User owner=new User("Fictional owner",UUID.randomUUID()+"@example.invalid","test-only");
            User other=new User("Fictional other",UUID.randomUUID()+"@example.invalid","test-only");
            entities.persist(owner);entities.persist(other);ids[0]=owner.getId();ids[1]=other.getId();
            Account account=new Account();account.setUser(owner);account.setName("Fictional bank");
            account.setType(AccountType.BANK);account.setBalance(new BigDecimal("100.00"));entities.persist(account);ids[2]=account.getId();
            for(int i=0;i<2;i++){Category c=new Category();c.setUser(owner);c.setName("Fictional "+i);
                c.setType(TransactionType.EXPENSE);entities.persist(c);ids[3+i]=c.getId();}
        });
        CreateTransactionRequest input=new CreateTransactionRequest();input.setClientRequestId(UUID.randomUUID());
        input.setType(TransactionType.EXPENSE);input.setAmount(new BigDecimal("10.00"));
        input.setSourceAccountId(ids[2]);input.setCategoryId(ids[3]);input.setDescription("Fictional purchase");
        long id=transactions.createTransaction(ids[0],input);
        UpdateTransactionCategoryRequest correction=new UpdateTransactionCategoryRequest();
        correction.setCategoryId(ids[4]);correction.setExpectedRevision(0L);
        assertEquals(404,assertThrows(ResponseStatusException.class,
                ()->transactions.updateTransactionCategory(ids[1],id,correction)).getStatusCode().value());
        transactions.updateTransactionCategory(ids[0],id,correction);
        assertEquals(409,assertThrows(ResponseStatusException.class,
                ()->transactions.updateTransactionCategory(ids[0],id,correction)).getStatusCode().value());
        assertEquals(409,assertThrows(ResponseStatusException.class,
                ()->transactions.removeTransactionCategory(ids[0],id,0L)).getStatusCode().value());
        assertEquals(1,transactions.getTransactionById(ids[0],id).getRevision());
        assertEquals(ids[4],transactions.getTransactionById(ids[0],id).getCategoryId());
        assertEquals("90.00",jdbc.sql("SELECT balance FROM accounts WHERE id=:id").param("id",ids[2])
                .query(BigDecimal.class).single().setScale(2).toPlainString());
        transactions.removeTransactionCategory(ids[0],id,1L);
        assertNull(transactions.getTransactionById(ids[0],id).getCategoryId());
        assertEquals("90.00",jdbc.sql("SELECT balance FROM accounts WHERE id=:id").param("id",ids[2])
                .query(BigDecimal.class).single().setScale(2).toPlainString());
    }
}
