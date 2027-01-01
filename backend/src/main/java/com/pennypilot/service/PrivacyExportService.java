package com.pennypilot.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Explicit column allowlist: authentication tables and internal replay fingerprints are never exported. */
@Service
public class PrivacyExportService {
    private final JdbcClient jdbc;
    public PrivacyExportService(JdbcClient jdbc) { this.jdbc=jdbc; }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> export(long user) {
        var profile=rows("SELECT id,email,name,verified_phone,onboarded,ledger_currency,reimbursement_mode,hide_balances FROM users WHERE id=:user",user);
        if(profile.size()!=1)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var result=new LinkedHashMap<String,Object>();
        result.put("format","dhan-folio-user-export");result.put("version",16);result.put("exportedAt",Instant.now().toString());
        result.put("profile",profile.get(0));
        result.put("accounts",rows("SELECT id,name,type,archived,balance,opening_balance,currency,provider,created_at FROM accounts WHERE user_id=:user ORDER BY id",user));
        result.put("categories",rows("SELECT id,name,type,archived FROM categories WHERE user_id=:user ORDER BY id",user));
        result.put("transactions",rows("SELECT id,type,amount,native_amount,native_currency,ledger_per_native,conversion_date,category_id,source_account_id,destination_account_id,description,merchant,note,payment_source,occurred_at,created_at,revision,deleted_at FROM transactions WHERE user_id=:user ORDER BY id",user));
        result.put("refunds",rows("SELECT id,original_transaction_id,account_id,amount,native_amount,reason,created_at FROM refunds WHERE user_id=:user ORDER BY id",user));
        result.put("budgets",rows("SELECT id,category_id,limit_amount,budget_year,budget_month,rollover_mode,period_start,period_end,planned_amount FROM budgets WHERE user_id=:user ORDER BY id",user));
        result.put("reconciliations",rows("SELECT r.id,r.account_id,r.before_balance,r.after_balance,r.note,r.created_at FROM account_reconciliations r JOIN accounts a ON a.id=r.account_id WHERE a.user_id=:user ORDER BY r.id",user));
        result.put("loans",rows("SELECT id,opening_account_id,direction,party,principal,outstanding,currency,created_at FROM loans WHERE user_id=:user ORDER BY id",user));
        result.put("loanEvents",rows("SELECT id,loan_id,account_id,kind,amount,account_delta,balance_after,reverses_event_id,created_at FROM loan_events WHERE user_id=:user ORDER BY id",user));
        result.put("savingsGoals",rows("SELECT id,account_id,name,target_amount,archived,created_at FROM savings_goals WHERE user_id=:user ORDER BY id",user));
        result.put("currencyTransfers",rows("SELECT id,source_account_id,destination_account_id,source_currency,destination_currency,source_amount,destination_amount,rate,source_fee,rate_source,created_at FROM fx_transfers WHERE user_id=:user ORDER BY id",user));
        result.put("valuationRates",rows("SELECT id,currency,ledger_currency,ledger_per_unit,rate_date,created_at FROM fx_valuation_rates WHERE user_id=:user ORDER BY id",user));
        result.put("recurringPlans",rows("SELECT id,title,type,amount,source_id,destination_id,category_id,first_date,next_date,frequency,reminder_days,auto_post,paused,last_error,replaces_plan_id FROM recurring_plans WHERE user_id=:user ORDER BY id",user));
        result.put("recurringOccurrences",rows("SELECT o.plan_id,o.due_date,o.action,o.transaction_id FROM recurring_occurrences o JOIN recurring_plans p ON p.id=o.plan_id WHERE p.user_id=:user ORDER BY o.plan_id,o.due_date",user));
        result.put("friends",rows("SELECT id,name,email,phone,archived,created_at,updated_at FROM friends WHERE owner_id=:user ORDER BY id",user));
        result.put("groups",rows("SELECT id,name,description,archived,created_at,updated_at FROM expense_groups WHERE owner_id=:user ORDER BY id",user));
        result.put("groupMembers",rows("SELECT m.id,m.group_id,m.friend_id,m.active,m.joined_at FROM expense_group_members m JOIN expense_groups g ON g.id=m.group_id WHERE g.owner_id=:user ORDER BY m.id",user));
        result.put("sharedExpenses",rows("SELECT id,group_id,title,description,amount,spent_at,paid_by_friend_id,source_transaction_id,category_id,split_mode,voided,created_at,updated_at FROM shared_expenses WHERE owner_id=:user ORDER BY id",user));
        result.put("sharedSplits",rows("SELECT s.id,s.shared_expense_id,s.friend_id,s.participant_key,s.amount,s.created_at FROM shared_expense_splits s JOIN shared_expenses e ON e.id=s.shared_expense_id WHERE e.owner_id=:user ORDER BY s.id",user));
        result.put("groupSettlements",rows("SELECT id,group_id,from_friend_id,to_friend_id,amount,note,settled_at,voided,created_at,linked_transaction_id FROM group_settlements WHERE owner_id=:user ORDER BY id",user));
        result.put("upiReviews",rows("SELECT id,client_event_id,amount,direction,counterparty,occurred_at,received_at,reference_id,confirmed_reference_id,status,reviewed_at,linked_transaction_id,source_package,possible_duplicate_of_capture_id FROM upi_captures WHERE user_id=:user ORDER BY id",user));
        result.put("receipts",rows("SELECT r.id,r.transaction_id,r.shared_expense_id,r.upi_capture_id,r.media_type,r.image FROM receipt_attachments r LEFT JOIN transactions t ON t.id=r.transaction_id LEFT JOIN shared_expenses e ON e.id=r.shared_expense_id LEFT JOIN upi_captures u ON u.id=r.upi_capture_id WHERE t.user_id=:user OR e.owner_id=:user OR u.user_id=:user ORDER BY r.id",user));
        result.put("statementPostedRows",rows("SELECT account_id,row_hash,transaction_id,created_at,match_kind,unlinked_at,unlink_revision,unlink_request_id,unlink_note FROM statement_posted_rows WHERE user_id=:user ORDER BY account_id,row_hash",user));
        result.put("statementRelinks",rows("SELECT account_id,row_hash,previous_transaction_id,transaction_id,reviewed_revision,request_id,created_at FROM statement_relinks WHERE user_id=:user ORDER BY account_id,row_hash",user));
        return result;
    }

    private List<Map<String,Object>> rows(String sql,long user) {
        return jdbc.sql(sql).param("user",user).query((rs,index)->{
            ResultSetMetaData metadata=rs.getMetaData();Map<String,Object> row=new LinkedHashMap<>();
            for(int i=1;i<=metadata.getColumnCount();i++){
                Object value;
                if(metadata.getColumnType(i)==Types.BIT)value=rs.getBoolean(i);
                else value=rs.getObject(i);
                if(value instanceof BigDecimal decimal)value=decimal.toPlainString();
                else if(value instanceof byte[] bytes)value=Base64.getEncoder().encodeToString(bytes);
                else if(value!=null && (metadata.getColumnType(i)==Types.TIMESTAMP || metadata.getColumnType(i)==Types.TIMESTAMP_WITH_TIMEZONE))
                    value=rs.getObject(i,LocalDateTime.class).toInstant(java.time.ZoneOffset.UTC).toString();
                else if(value instanceof java.sql.Date date)value=date.toLocalDate().toString();
                else if(value instanceof LocalDateTime dateTime)value=dateTime.toString()+"Z";
                else if(value instanceof LocalDate date)value=date.toString();
                row.put(metadata.getColumnLabel(i),value);
            }
            return row;
        }).list();
    }
}
