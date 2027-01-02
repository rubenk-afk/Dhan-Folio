package com.pennypilot.service;

import com.pennypilot.MySqlIntegrationTest;
import com.pennypilot.dto.CreateRefundRequest;
import com.pennypilot.dto.CreateBudgetRequest;
import com.pennypilot.dto.CreateTransactionRequest;
import com.pennypilot.dto.TransactionMutationRequest;
import com.pennypilot.dto.UpdateFinancialTransactionRequest;
import com.pennypilot.dto.UpdateForeignFinancialTransactionRequest;
import com.pennypilot.entity.*;
import com.pennypilot.repository.AccountRepository;
import com.pennypilot.repository.CategoryRepository;
import com.pennypilot.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ForeignCashEntryTests extends MySqlIntegrationTest {
    @Autowired UserRepository users;
    @Autowired AccountRepository accounts;
    @Autowired CategoryRepository categories;
    @Autowired TransactionService transactions;
    @Autowired RefundService refunds;
    @Autowired AnalyticsService analytics;
    @Autowired BudgetService budgets;
    @Autowired PrivacyExportService exports;
    @Autowired EncryptedBackupService backups;
    @Autowired BackupRestoreService restore;
    @Autowired LoanGoalService loans;
    @Autowired JdbcClient jdbc;
    final JsonMapper json=JsonMapper.builder().build();
    final ZoneId zone=ZoneId.of("Asia/Kolkata");

    User user(){return users.save(new User("Fictional FX",UUID.randomUUID()+"@example.invalid","fixture"));}
    Account account(User user,String currency,String opening){
        Account account=new Account();account.setUser(user);account.setType(AccountType.BANK);
        account.setName("Fixture "+currency);account.setCurrency(currency);
        account.setBalance(new BigDecimal(opening));account.setOpeningBalance(new BigDecimal(opening));
        account.setCreatedAt(Instant.now());return accounts.save(account);
    }
    CreateTransactionRequest entry(TransactionType type,Account account,String nativeAmount,String ledgerAmount,String rate){
        CreateTransactionRequest request=new CreateTransactionRequest();request.setType(type);
        request.setDescription("Fictional foreign entry");request.setAmount(new BigDecimal(ledgerAmount));
        request.setNativeAmount(new BigDecimal(nativeAmount));request.setLedgerPerNative(new BigDecimal(rate));
        request.setConversionDate(LocalDate.now(zone));request.setOccurredAt(Instant.now());
        request.setClientRequestId(UUID.randomUUID());
        if(type==TransactionType.EXPENSE)request.setSourceAccountId(account.getId());
        else request.setDestinationAccountId(account.getId());
        return request;
    }
    void status(int expected,Runnable action){assertEquals(expected,assertThrows(ResponseStatusException.class,action::run).getStatusCode().value());}
    void balance(Account account,String expected){assertEquals(0,new BigDecimal(expected).compareTo(accounts.findById(account.getId()).orElseThrow().getBalance()));}

    @Test void statementRelinkHistorySurvivesEncryptedRestoreWithoutCashMovement(){
        User owner=user();Account inr=account(owner,"INR","100.00");
        CreateTransactionRequest purchase=new CreateTransactionRequest();purchase.setType(TransactionType.EXPENSE);
        purchase.setAmount(new BigDecimal("9.00"));purchase.setDescription("Fictional relink purchase");
        purchase.setSourceAccountId(inr.getId());purchase.setClientRequestId(UUID.randomUUID());
        long id=transactions.createTransaction(owner.getId(),purchase);balance(inr,"91.00");
        String fingerprint="a".repeat(64);
        jdbc.sql("INSERT INTO statement_posted_rows(user_id,account_id,row_hash,transaction_id,created_at,match_kind,"+
                "unlinked_at,unlink_revision,unlink_request_id,unlink_note) VALUES(:user,:account,:hash,:transaction,"+
                "UTC_TIMESTAMP(6),'MATCHED',UTC_TIMESTAMP(6),0,:request,'Fictional prior undo')")
                .param("user",owner.getId()).param("account",inr.getId()).param("hash",fingerprint)
                .param("transaction",id).param("request",UUID.randomUUID().toString()).update();
        jdbc.sql("INSERT INTO statement_relinks(user_id,account_id,row_hash,previous_transaction_id,"+
                "transaction_id,reviewed_revision,request_id,created_at) VALUES(:user,:account,:hash,:previous,"+
                ":transaction,0,:request,UTC_TIMESTAMP(6))")
                .param("user",owner.getId()).param("account",inr.getId()).param("hash",fingerprint)
                .param("previous",id).param("transaction",id).param("request",UUID.randomUUID().toString()).update();
        var snapshot=exports.export(owner.getId());assertEquals(16,snapshot.get("version"));
        BackupRestoreService.validateRestorable(json.readTree(json.writeValueAsString(snapshot)));
        String phrase="fictional statement relink backup";var envelope=backups.create(owner.getId(),phrase);
        @SuppressWarnings("unchecked") var history=(List<Map<String,Object>>)snapshot.get("statementRelinks");
        history.getFirst().put("transaction_id",-1);
        assertThrows(ResponseStatusException.class,()->BackupRestoreService.validateRestorable(
                json.readTree(json.writeValueAsString(snapshot))));
        jdbc.sql("DELETE FROM statement_relinks WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM statement_posted_rows WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM transactions WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM accounts WHERE user_id=:user").param("user",owner.getId()).update();
        UUID session=UUID.randomUUID();var preview=restore.preview(owner.getId(),session,phrase,envelope);
        assertTrue(preview.restoreAvailable(),preview.message());
        assertEquals("RESTORED",restore.restore(owner.getId(),session,phrase,envelope,
                preview.restoreToken(),"RESTORE MY EMPTY LEDGER").status());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM statement_relinks WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
        assertEquals(0,new BigDecimal("91.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE user_id=:user")
                .param("user",owner.getId()).query(BigDecimal.class).single()));
    }

    @Test void adjustedLoanOpeningExportsAValidatedVersionFifteenHistory(){
        User owner=user();Account inr=account(owner,"INR","1000.00");
        long id=loans.open(owner.getId(),new LoanGoalService.OpenLoan(UUID.randomUUID(),inr.getId(),
                "LENT","Fictional lender",new BigDecimal("100.00")));
        loans.repay(owner.getId(),id,new LoanGoalService.RepayLoan(UUID.randomUUID(),inr.getId(),new BigDecimal("30.00")));
        loans.correctOpening(owner.getId(),id,new LoanGoalService.CorrectOpening(UUID.randomUUID(),
                loans.events(owner.getId(),id).getLast().id(),new BigDecimal("100.00"),new BigDecimal("120.00")));
        var snapshot=exports.export(owner.getId());assertEquals(16,snapshot.get("version"));
        BackupRestoreService.validateRestorable(json.readTree(json.writeValueAsString(snapshot)));
        String phrase="fictional corrected loan backup";var envelope=backups.create(owner.getId(),phrase);
        @SuppressWarnings("unchecked") var rows=(List<Map<String,Object>>)snapshot.get("loanEvents");
        rows.getLast().put("account_delta","20.00");
        assertThrows(ResponseStatusException.class,()->BackupRestoreService.validateRestorable(
                json.readTree(json.writeValueAsString(snapshot))));
        jdbc.sql("DELETE FROM loan_events WHERE user_id=:owner").param("owner",owner.getId()).update();
        jdbc.sql("DELETE FROM loans WHERE user_id=:owner").param("owner",owner.getId()).update();
        jdbc.sql("DELETE FROM accounts WHERE user_id=:owner").param("owner",owner.getId()).update();
        UUID session=UUID.randomUUID();var preview=restore.preview(owner.getId(),session,phrase,envelope);
        assertTrue(preview.restoreAvailable(),preview.message());
        assertEquals("RESTORED",restore.restore(owner.getId(),session,phrase,envelope,
                preview.restoreToken(),"RESTORE MY EMPTY LEDGER").status());
        assertEquals(0,new BigDecimal("120.00").compareTo(loans.loans(owner.getId()).getFirst().principal()));
        assertEquals(0,new BigDecimal("90.00").compareTo(loans.loans(owner.getId()).getFirst().outstanding()));
        assertEquals(0,new BigDecimal("910.00").compareTo(accounts.findAll().stream()
                .filter(a->a.getUser().getId().equals(owner.getId())).findFirst().orElseThrow().getBalance()));
    }

    @Test void reviewedForeignCorrectionMovesNativeCashOnceAndRecalculatesReports(){
        User owner=user(),other=user();Account first=account(owner,"USD","10.00"),second=account(owner,"USD","4.00");
        long id=transactions.createTransaction(owner.getId(),entry(TransactionType.EXPENSE,first,"2.00","160.50","80.25"));
        long revision=transactions.getTransactionById(owner.getId(),id).getRevision();
        var edit=new UpdateForeignFinancialTransactionRequest(revision,second.getId(),new BigDecimal("3.00"),
                new BigDecimal("240.75"),new BigDecimal("80.25"),LocalDate.now(zone),UUID.randomUUID());
        status(404,()->transactions.updateForeignFinancial(other.getId(),id,edit));
        transactions.updateForeignFinancial(owner.getId(),id,edit);
        balance(first,"10.00");balance(second,"1.00");
        transactions.updateForeignFinancial(owner.getId(),id,edit);
        balance(first,"10.00");balance(second,"1.00");
        status(409,()->transactions.updateForeignFinancial(owner.getId(),id,
                new UpdateForeignFinancialTransactionRequest(revision,second.getId(),new BigDecimal("2.00"),
                        new BigDecimal("160.50"),new BigDecimal("80.25"),LocalDate.now(zone),UUID.randomUUID())));
        var shown=transactions.getTransactionById(owner.getId(),id);
        assertEquals("3.00",shown.getExactNativeAmount());
        assertEquals(0,new BigDecimal("240.75").compareTo(shown.getAmount()));
        var today=LocalDate.now(zone);
        assertEquals(0,new BigDecimal("240.75").compareTo(analytics.getMonthlySummary(owner.getId(),today.getYear(),today.getMonthValue()).getTotalExpenses()));
        BackupRestoreService.validateRestorable(json.readTree(json.writeValueAsString(exports.export(owner.getId()))));
    }

    @Test void foreignCorrectionRejectsInvalidRateCurrencyAndRefund(){
        User owner=user();Account usd=account(owner,"USD","10.00"),eur=account(owner,"EUR","10.00");
        long id=transactions.createTransaction(owner.getId(),entry(TransactionType.EXPENSE,usd,"2.00","160.50","80.25"));
        long rev=transactions.getTransactionById(owner.getId(),id).getRevision();
        var key=UUID.randomUUID();
        status(409,()->transactions.updateForeignFinancial(owner.getId(),id,
                new UpdateForeignFinancialTransactionRequest(rev,eur.getId(),new BigDecimal("2.00"),
                        new BigDecimal("160.50"),new BigDecimal("80.25"),LocalDate.now(zone),key)));
        status(400,()->transactions.updateForeignFinancial(owner.getId(),id,
                new UpdateForeignFinancialTransactionRequest(rev,usd.getId(),new BigDecimal("2.00"),
                        new BigDecimal("160.51"),new BigDecimal("80.25"),LocalDate.now(zone),key)));
        CreateRefundRequest refund=new CreateRefundRequest();refund.setAmount(new BigDecimal("80.25"));
        refund.setNativeAmount(new BigDecimal("1.00"));refund.setClientRequestId(UUID.randomUUID());
        refunds.createRefund(owner.getId(),id,refund);
        status(409,()->transactions.updateForeignFinancial(owner.getId(),id,
                new UpdateForeignFinancialTransactionRequest(rev,usd.getId(),new BigDecimal("2.00"),
                        new BigDecimal("160.50"),new BigDecimal("80.25"),LocalDate.now(zone),key)));
        balance(usd,"9.00");
    }

    @Test void incomeCorrectionRejectsReconciledTargetAndMovesCashOnlyAfterReview(){
        User owner=user();Account first=account(owner,"USD","10.00"),second=account(owner,"USD","1.00");
        long id=transactions.createTransaction(owner.getId(),entry(TransactionType.INCOME,first,"2.00","160.50","80.25"));
        var edit=new UpdateForeignFinancialTransactionRequest(transactions.getTransactionById(owner.getId(),id).getRevision(),
                second.getId(),new BigDecimal("3.00"),new BigDecimal("240.75"),
                new BigDecimal("80.25"),LocalDate.now(zone),UUID.randomUUID());
        jdbc.sql("INSERT INTO account_reconciliations(account_id,request_id,before_balance,after_balance,created_at) "+
                "VALUES(:account,:key,1,1,UTC_TIMESTAMP(6))")
                .param("account",second.getId()).param("key",UUID.randomUUID().toString()).update();
        status(409,()->transactions.updateForeignFinancial(owner.getId(),id,edit));
        balance(first,"12.00");balance(second,"1.00");
        jdbc.sql("DELETE FROM account_reconciliations WHERE account_id=:account")
                .param("account",second.getId()).update();
        transactions.updateForeignFinancial(owner.getId(),id,edit);
        balance(first,"10.00");balance(second,"4.00");
    }

    @Test void postingUsesNativeCashAndFixedLedgerAmountWithReplayAndOwnerChecks(){
        User owner=user(),other=user();Account usd=account(owner,"USD","10.00");
        Category category=new Category();category.setUser(owner);category.setName("Fictional groceries");
        category.setType(TransactionType.EXPENSE);category=categories.save(category);
        var expense=entry(TransactionType.EXPENSE,usd,"2.00","160.50","80.25");
        expense.setCategoryId(category.getId());
        long id=transactions.createTransaction(owner.getId(),expense);
        assertEquals(id,transactions.createTransaction(owner.getId(),expense));balance(usd,"8.00");
        var shown=transactions.getTransactionById(owner.getId(),id);
        assertEquals("2.00",shown.getExactNativeAmount());assertEquals("USD",shown.getNativeCurrency());
        assertEquals(0,new BigDecimal("160.50").compareTo(shown.getAmount()));
        status(404,()->transactions.getTransactionById(other.getId(),id));
        expense.setAmount(new BigDecimal("161.00"));
        status(409,()->transactions.createTransaction(owner.getId(),expense));balance(usd,"8.00");
        var income=entry(TransactionType.INCOME,usd,"1.00","80.25","80.25");
        transactions.createTransaction(owner.getId(),income);balance(usd,"9.00");
        var month=LocalDate.now(zone);
        var report=analytics.getMonthlySummary(owner.getId(),month.getYear(),month.getMonthValue());
        assertEquals(0,new BigDecimal("160.50").compareTo(report.getTotalExpenses()));
        assertEquals(0,new BigDecimal("80.25").compareTo(report.getTotalIncome()));
        CreateBudgetRequest budget=new CreateBudgetRequest();budget.setCategoryId(category.getId());
        budget.setYear(month.getYear());budget.setMonth(month.getMonthValue());
        budget.setLimitAmount(new BigDecimal("200.00"));budgets.createBudget(owner.getId(),budget);
        assertEquals("160.50",budgets.getMonthlyBudgets(owner.getId(),month.getYear(),month.getMonthValue())
                .getFirst().getExactSpent());
        assertEquals(0,BigDecimal.ZERO.compareTo(analytics.getMonthlySummary(other.getId(),month.getYear(),month.getMonthValue()).getTotalExpenses()));
    }

    @Test void invalidConversionsAndUnreviewedRefundOrFinancialEditCannotMoveCash(){
        User owner=user(),other=user();Account usd=account(owner,"USD","10.00"),foreign=account(other,"USD","10.00");
        var bad=entry(TransactionType.EXPENSE,usd,"2.00","160.51","80.25");
        status(400,()->transactions.createTransaction(owner.getId(),bad));balance(usd,"10.00");
        bad.setAmount(new BigDecimal("160.50"));bad.setConversionDate(LocalDate.now(zone).plusDays(1));
        status(400,()->transactions.createTransaction(owner.getId(),bad));
        bad.setConversionDate(LocalDate.now(zone));bad.setSourceAccountId(foreign.getId());
        status(404,()->transactions.createTransaction(owner.getId(),bad));
        bad.setSourceAccountId(usd.getId());long id=transactions.createTransaction(owner.getId(),bad);balance(usd,"8.00");
        CreateRefundRequest refund=new CreateRefundRequest();refund.setAmount(new BigDecimal("1.00"));
        status(400,()->refunds.createRefund(owner.getId(),id,refund));balance(usd,"8.00");
        var edit=new UpdateFinancialTransactionRequest(0L,new BigDecimal("160.50"),usd.getId(),null,
                "Changed",null,null,null);
        status(409,()->transactions.updateFinancial(owner.getId(),id,edit));balance(usd,"8.00");
    }

    @Test void reviewedTrashAndRestoreUseNativeAmountAndExportValidatesSnapshot(){
        User owner=user();Account usd=account(owner,"USD","10.00");
        var request=entry(TransactionType.EXPENSE,usd,"2.00","160.50","80.25");
        long id=transactions.createTransaction(owner.getId(),request);balance(usd,"8.00");
        var revision=transactions.getTransactionById(owner.getId(),id).getRevision();
        var delete=new TransactionMutationRequest(revision,UUID.randomUUID());
        transactions.trash(owner.getId(),id,delete);transactions.trash(owner.getId(),id,delete);balance(usd,"10.00");
        var trashed=transactions.getTrash(owner.getId()).stream().filter(t->t.id()==id).findFirst().orElseThrow();
        assertEquals("USD",trashed.nativeCurrency());
        assertEquals("160.50",trashed.exactAmount());
        assertEquals("2.00",trashed.exactNativeAmount());
        assertEquals(usd.getId(),trashed.sourceAccountId());
        assertNull(trashed.destinationAccountId());
        assertEquals("MANUAL",trashed.paymentSource());
        var restore=new TransactionMutationRequest(trashed.revision(),UUID.randomUUID());
        transactions.restore(owner.getId(),id,restore);transactions.restore(owner.getId(),id,restore);balance(usd,"8.00");
        var snapshot=exports.export(owner.getId());assertEquals(16,snapshot.get("version"));
        BackupRestoreService.validateRestorable(json.readTree(json.writeValueAsString(snapshot)));
        @SuppressWarnings("unchecked") var rows=(List<Map<String,Object>>)snapshot.get("transactions");
        rows.getFirst().put("native_amount","3.00");
        assertThrows(ResponseStatusException.class,()->BackupRestoreService.validateRestorable(
                json.readTree(json.writeValueAsString(snapshot))));
    }

    @Test void encryptedBackupRestoresForeignSnapshotIntoTheSameDisposableEmptyLedger(){
        User owner=user();Account usd=account(owner,"USD","10.00");
        long entry=transactions.createTransaction(owner.getId(),
                entry(TransactionType.EXPENSE,usd,"2.00","160.50","80.25"));
        CreateRefundRequest receipt=new CreateRefundRequest();receipt.setAmount(new BigDecimal("80.25"));
        receipt.setNativeAmount(new BigDecimal("1.00"));receipt.setClientRequestId(UUID.randomUUID());
        refunds.createRefund(owner.getId(),entry,receipt);
        String phrase="fictional foreign backup phrase";
        var envelope=backups.create(owner.getId(),phrase);
        // This fixture alone is cleared to exercise the empty-ledger restore boundary.
        jdbc.sql("DELETE FROM refunds WHERE user_id=:owner").param("owner",owner.getId()).update();
        jdbc.sql("DELETE FROM transactions WHERE user_id=:owner").param("owner",owner.getId()).update();
        jdbc.sql("DELETE FROM accounts WHERE user_id=:owner").param("owner",owner.getId()).update();
        UUID session=UUID.randomUUID();var preview=restore.preview(owner.getId(),session,phrase,envelope);
        assertTrue(preview.restoreAvailable(),preview.message());
        assertEquals(1,preview.counts().get("transactions"));assertEquals(1,preview.counts().get("refunds"));
        var result=restore.restore(owner.getId(),session,phrase,envelope,preview.restoreToken(),"RESTORE MY EMPTY LEDGER");
        assertEquals("RESTORED",result.status());
        assertEquals("ALREADY_RESTORED",restore.restore(owner.getId(),session,phrase,envelope,
                preview.restoreToken(),"RESTORE MY EMPTY LEDGER").status());
        var restored=jdbc.sql("SELECT t.amount,t.native_amount,t.native_currency,t.ledger_per_native,a.balance "+
                "FROM transactions t JOIN accounts a ON a.id=t.source_account_id WHERE t.user_id=:owner")
                .param("owner",owner.getId()).query((rs,n)->List.of(rs.getBigDecimal(1),rs.getBigDecimal(2),
                        rs.getString(3),rs.getBigDecimal(4),rs.getBigDecimal(5))).single();
        assertEquals(0,new BigDecimal("160.50").compareTo((BigDecimal)restored.get(0)));
        assertEquals(0,new BigDecimal("2.00").compareTo((BigDecimal)restored.get(1)));
        assertEquals("USD",restored.get(2));
        assertEquals(0,new BigDecimal("80.25").compareTo((BigDecimal)restored.get(3)));
        assertEquals(0,new BigDecimal("9.00").compareTo((BigDecimal)restored.get(4)));
        assertEquals(0,new BigDecimal("1.00").compareTo(jdbc.sql("SELECT native_amount FROM refunds WHERE user_id=:owner")
                .param("owner",owner.getId()).query(BigDecimal.class).single()));
        assertNotEquals(entry,transactions.getUserTransactions(owner.getId()).getFirst().getId());
    }

    @Test void foreignRefundsMoveNativeCashAndAllocateFinalReportingCentExactly(){
        User owner=user(),other=user();Account usd=account(owner,"USD","10.00");
        long expense=transactions.createTransaction(owner.getId(),
                entry(TransactionType.EXPENSE,usd,"3.00","1.00","0.333333333333"));
        balance(usd,"7.00");
        String[] ledger={"0.33","0.34","0.33"};
        for(int i=0;i<3;i++){
            CreateRefundRequest receipt=new CreateRefundRequest();receipt.setAmount(new BigDecimal(ledger[i]));
            receipt.setNativeAmount(new BigDecimal("1.00"));receipt.setClientRequestId(UUID.randomUUID());
            long id=refunds.createRefund(owner.getId(),expense,receipt);
            assertEquals(id,refunds.createRefund(owner.getId(),expense,receipt));
            balance(usd,(8+i)+".00");
            status(404,()->refunds.createRefund(other.getId(),expense,receipt));
        }
        assertEquals(3,refunds.getRefunds(owner.getId(),expense).size());
        assertEquals("1.00",refunds.getRefunds(owner.getId(),expense).getFirst().exactNativeAmount());
        CreateRefundRequest excess=new CreateRefundRequest();excess.setAmount(new BigDecimal("0.01"));
        excess.setNativeAmount(new BigDecimal("0.01"));excess.setClientRequestId(UUID.randomUUID());
        status(409,()->refunds.createRefund(owner.getId(),expense,excess));balance(usd,"10.00");
        var month=LocalDate.now(zone);var report=analytics.getMonthlySummary(owner.getId(),month.getYear(),month.getMonthValue());
        assertEquals(0,new BigDecimal("1.00").compareTo(report.getTotalRefunds()));
        var snapshot=exports.export(owner.getId());
        BackupRestoreService.validateRestorable(json.readTree(json.writeValueAsString(snapshot)));
        @SuppressWarnings("unchecked") var rows=(List<Map<String,Object>>)snapshot.get("refunds");
        rows.getFirst().put("native_amount","1.01");
        assertThrows(ResponseStatusException.class,()->BackupRestoreService.validateRestorable(
                json.readTree(json.writeValueAsString(snapshot))));
    }
}
