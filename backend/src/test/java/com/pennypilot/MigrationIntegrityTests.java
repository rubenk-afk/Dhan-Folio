package com.pennypilot;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

class MigrationIntegrityTests extends MySqlIntegrationTest {
    @Autowired Flyway flyway;
    @Autowired JdbcTemplate jdbc;
    @Autowired Environment environment;
    Long fixtureUser, fixtureAccount;
    @org.junit.jupiter.api.BeforeEach void fixture() {
        String email=java.util.UUID.randomUUID()+"@example.invalid";
        jdbc.update("INSERT INTO users(name,email,password_hash) VALUES ('Migration test',?,'unused')",email);
        fixtureUser=jdbc.queryForObject("SELECT id FROM users WHERE email=?",Long.class,email);
        jdbc.update("INSERT INTO accounts(user_id,name,type,balance,archived) VALUES (?,'Migration test','BANK',100,false)",fixtureUser);
        fixtureAccount=jdbc.queryForObject("SELECT id FROM accounts WHERE user_id=?",Long.class,fixtureUser);
    }
    @Test void migrationsHaveNoPendingChangesAndHibernateOnlyValidates() {
        flyway.validate();assertEquals("31",flyway.info().current().getVersion().toString());assertEquals(0,flyway.info().pending().length);
        assertEquals("validate",environment.getProperty("spring.jpa.hibernate.ddl-auto"));assertFalse(flyway.getConfiguration().isBaselineOnMigrate());assertTrue(flyway.getConfiguration().isCleanDisabled());
    }
    @Test void databaseRejectsNegativeAccountBalance() {
        Long id=fixtureAccount;
        rejectsCheck(()->jdbc.update("UPDATE accounts SET balance=-1 WHERE id=?",id));
        assertTrue(jdbc.queryForObject("SELECT balance >= 0 FROM accounts WHERE id=?",Boolean.class,id));
    }
    @Test void databaseRejectsConfirmedCaptureWithoutLinkedTransaction() {
        // Select an existing pending row; leave every fixture intact even if test ordering changes.
        Long user=fixtureUser;
        rejectsCheck(()->jdbc.update("INSERT INTO upi_captures (user_id,client_event_id,direction,amount,source_package,occurred_at,received_at,status) VALUES (?,?,'DEBIT',1,'com.test',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),'CONFIRMED')",user,java.util.UUID.randomUUID().toString()));
    }
    private void rejectsCheck(Runnable operation) {
        var error=assertThrows(org.springframework.dao.DataAccessException.class,operation::run);
        assertInstanceOf(java.sql.SQLException.class,error.getMostSpecificCause());
        assertEquals(3819,((java.sql.SQLException)error.getMostSpecificCause()).getErrorCode());
    }
}
