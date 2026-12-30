package com.pennypilot.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Deletes only the authenticated user's local database records; external identities and downloaded files are separate. */
@Service
public class AccountDeletionService {
    public static final String CONFIRMATION="DELETE MY DHAN FOLIO DATA";
    private static final String[] SECTIONS={"accounts","categories","transactions","refunds","budgets",
            "reconciliations","loans","loanEvents","savingsGoals","currencyTransfers","valuationRates","recurringPlans",
            "recurringOccurrences","friends","groups","groupMembers","sharedExpenses","sharedSplits",
            "groupSettlements","upiReviews","receipts"};
    // Children precede parents. Every statement is owner-scoped; restrictive FKs fail the whole transaction.
    private static final String[] DELETE_SQL={
            "DELETE FROM statement_posted_rows WHERE user_id=:user",
            "DELETE FROM statement_reviews WHERE user_id=:user",
            "DELETE FROM receipt_attachments WHERE transaction_id IN (SELECT id FROM transactions WHERE user_id=:user) OR shared_expense_id IN (SELECT id FROM shared_expenses WHERE owner_id=:user) OR upi_capture_id IN (SELECT id FROM upi_captures WHERE user_id=:user)",
            "DELETE FROM recurring_occurrences WHERE plan_id IN (SELECT id FROM recurring_plans WHERE user_id=:user)",
            "DELETE FROM shared_expense_splits WHERE shared_expense_id IN (SELECT id FROM shared_expenses WHERE owner_id=:user)",
            "DELETE FROM expense_group_members WHERE group_id IN (SELECT id FROM expense_groups WHERE owner_id=:user)",
            "DELETE FROM group_settlements WHERE owner_id=:user",
            "DELETE FROM shared_expenses WHERE owner_id=:user",
            "DELETE FROM upi_captures WHERE user_id=:user",
            "DELETE FROM refunds WHERE user_id=:user",
            "DELETE FROM budgets WHERE user_id=:user",
            "DELETE FROM loan_events WHERE user_id=:user AND kind='REVERSAL'",
            "DELETE FROM loan_events WHERE user_id=:user",
            "DELETE FROM loans WHERE user_id=:user",
            "DELETE FROM savings_goals WHERE user_id=:user",
            "DELETE FROM fx_transfers WHERE user_id=:user",
            "DELETE FROM fx_valuation_rates WHERE user_id=:user",
            "DELETE FROM account_reconciliations WHERE account_id IN (SELECT id FROM accounts WHERE user_id=:user)",
            "UPDATE recurring_plans SET replaces_plan_id=NULL WHERE user_id=:user",
            "DELETE FROM recurring_plans WHERE user_id=:user",
            "DELETE FROM transactions WHERE user_id=:user",
            "DELETE FROM friends WHERE owner_id=:user",
            "DELETE FROM expense_groups WHERE owner_id=:user",
            "DELETE FROM categories WHERE user_id=:user",
            "DELETE FROM accounts WHERE user_id=:user",
            "DELETE FROM backup_restore_grants WHERE user_id=:user"
    };
    private final JdbcClient jdbc;
    private final PrivacyExportService exports;
    private final JsonMapper json;
    public AccountDeletionService(JdbcClient jdbc,PrivacyExportService exports,JsonMapper json){
        this.jdbc=jdbc;this.exports=exports;this.json=json;
    }
    public record Preview(String email,Map<String,Integer> counts,int activeSessions,boolean linkedIdentity,
                          String confirmationText,String previewToken,String message){}
    private record Grant(long user,String session,String snapshot,Instant expires){}
    private record Snapshot(String email,Map<String,Integer> counts,int activeSessions,boolean linkedIdentity,String hash){}
    private static ResponseStatusException conflict(String reason){return new ResponseStatusException(HttpStatus.CONFLICT,reason);}
    private static String hash(String value){
        try{return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private void lockUserAndSession(long user,UUID session){
        jdbc.sql("SELECT id FROM users WHERE id=:user FOR UPDATE").param("user",user).query(Long.class)
                .optional().orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if(session==null || jdbc.sql("SELECT id FROM auth_sessions WHERE id=:session AND user_id=:user AND expires_at>:now AND recent_auth_until>:now FOR UPDATE")
                .param("session",session.toString()).param("user",user).param("now",Instant.now().getEpochSecond())
                .query(String.class).optional().isEmpty())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Verify this device again before deleting local data");
    }
    private Snapshot snapshot(long user){
        Map<String,Object> data=exports.export(user);
        @SuppressWarnings("unchecked") Map<String,Object> profile=(Map<String,Object>)data.get("profile");
        Map<String,Integer> counts=new LinkedHashMap<>();
        for(String section:SECTIONS)counts.put(section,((List<?>)data.get(section)).size());
        counts.put("statementReviews",jdbc.sql("SELECT COUNT(*) FROM statement_reviews WHERE user_id=:user")
                .param("user",user).query(Integer.class).single());
        counts.put("postedStatementRows",jdbc.sql("SELECT COUNT(*) FROM statement_posted_rows WHERE user_id=:user")
                .param("user",user).query(Integer.class).single());
        List<String> sessions=jdbc.sql("SELECT id FROM auth_sessions WHERE user_id=:user AND expires_at>:now ORDER BY id")
                .param("user",user).param("now",Instant.now().getEpochSecond()).query(String.class).list();
        boolean linked=jdbc.sql("SELECT google_subject IS NOT NULL OR supabase_subject IS NOT NULL FROM users WHERE id=:user")
                .param("user",user).query(Boolean.class).single();
        data.remove("exportedAt"); // The timestamp is generated for each export and is not financial state.
        return new Snapshot((String)profile.get("email"),counts,sessions.size(),linked,
                hash(json.writeValueAsString(data)+"|"+json.writeValueAsString(counts)+"|"+
                        json.writeValueAsString(sessions)+"|"+linked));
    }
    @Transactional
    public Preview preview(long user,UUID session){
        lockUserAndSession(user,session);
        Snapshot snapshot=snapshot(user);
        // Only the latest preview can authorize deletion; the raw token is never stored.
        jdbc.sql("DELETE FROM account_deletion_grants WHERE user_id=:user").param("user",user).update();
        String token=UUID.randomUUID().toString()+UUID.randomUUID();
        jdbc.sql("INSERT INTO account_deletion_grants(user_id,session_id,token_hash,snapshot_hash,expires_at) VALUES(:user,:session,:token,:snapshot,:expires)")
                .param("user",user).param("session",session.toString()).param("token",hash(token))
                .param("snapshot",snapshot.hash()).param("expires",Timestamp.from(Instant.now().plusSeconds(600))).update();
        return new Preview(snapshot.email(),snapshot.counts(),snapshot.activeSessions(),snapshot.linkedIdentity(),CONFIRMATION,token,
                "This permanently removes local database records and revokes sessions. Downloaded files, device SMS, independent backups and external sign-in accounts are outside this deletion.");
    }
    @Transactional
    public void delete(long user,UUID session,String token,String confirmation){
        if(!CONFIRMATION.equals(confirmation))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Type the deletion confirmation exactly");
        if(token==null || token.length()>100)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Missing deletion preview token");
        lockUserAndSession(user,session);
        Grant grant=jdbc.sql("SELECT user_id,session_id,snapshot_hash,expires_at FROM account_deletion_grants WHERE token_hash=:token FOR UPDATE")
                .param("token",hash(token)).query((rs,n)->new Grant(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getTimestamp(4).toInstant()))
                .optional().orElseThrow(()->conflict("Deletion preview expired or changed"));
        if(grant.user()!=user || !session.toString().equals(grant.session()) || grant.expires().isBefore(Instant.now()))
            throw conflict("Deletion preview expired or belongs to another device");
        if(!grant.snapshot().equals(snapshot(user).hash()))throw conflict("Ledger changed after preview; review the impact again");
        try{
            for(String sql:DELETE_SQL)jdbc.sql(sql).param("user",user).update();
            if(jdbc.sql("DELETE FROM users WHERE id=:user").param("user",user).update()!=1)
                throw conflict("Account changed during deletion");
        }catch(DataIntegrityViolationException linked){
            throw conflict("A linked record could not be safely removed; no data was deleted");
        }
    }
}
