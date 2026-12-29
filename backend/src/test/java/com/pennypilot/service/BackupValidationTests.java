package com.pennypilot.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class BackupValidationTests {
    private final JsonMapper json=JsonMapper.builder().build();
    private static final String[] SECTIONS={"accounts","categories","transactions","refunds","budgets",
            "reconciliations","loans","loanEvents","savingsGoals","currencyTransfers","recurringPlans",
            "recurringOccurrences","friends","groups","groupMembers","sharedExpenses","sharedSplits",
            "groupSettlements","upiReviews","receipts","statementPostedRows"};
    private Map<String,Object> fixture(){Map<String,Object> data=new LinkedHashMap<>();
        data.put("format","dhan-folio-user-export");data.put("version",2);
        data.put("profile",Map.of("email","demo@example.invalid"));data.put("exportedAt","2026-12-29T00:00:00Z");
        for(String section:SECTIONS)data.put(section,new ArrayList<Map<String,Object>>());
        return data;
    }
    private Map<String,Integer> validate(Map<String,Object> data){return EncryptedBackupService.validate(json.readTree(json.writeValueAsString(data)));}
    @SuppressWarnings("unchecked") private static List<Map<String,Object>> rows(Map<String,Object> data,String section){
        return (List<Map<String,Object>>)data.get(section);
    }
    @Test void validEmptySnapshotHasAllSections(){assertEquals(21,validate(fixture()).size());
        var legacy=fixture();legacy.put("version",1);legacy.remove("statementPostedRows");
        assertEquals(21,validate(legacy).size());
        rows(legacy,"accounts").add(Map.of("id",1));
        assertThrows(ResponseStatusException.class,()->restorable(legacy));
    }
    @Test void duplicateIdsAndBrokenLinksFailClosed(){
        var duplicate=fixture();rows(duplicate,"accounts").add(Map.of("id",1));rows(duplicate,"accounts").add(Map.of("id",1));
        assertThrows(ResponseStatusException.class,()->validate(duplicate));
        var broken=fixture();rows(broken,"transactions").add(Map.of("id",1,"source_account_id",999));
        assertThrows(ResponseStatusException.class,()->validate(broken));
        var missing=fixture();missing.remove("refunds");assertThrows(ResponseStatusException.class,()->validate(missing));
        var required=fixture();rows(required,"refunds").add(Map.of("id",1));
        assertThrows(ResponseStatusException.class,()->validate(required));
    }
    @Test void duplicateOccurrenceAndReceiptWithoutSingleOwnerFailClosed(){
        var duplicate=fixture();rows(duplicate,"recurringPlans").add(Map.of("id",1));
        rows(duplicate,"recurringOccurrences").add(Map.of("plan_id",1,"due_date","2026-12-29"));
        rows(duplicate,"recurringOccurrences").add(Map.of("plan_id",1,"due_date","2026-12-29"));
        assertThrows(ResponseStatusException.class,()->validate(duplicate));
        var receipt=fixture();rows(receipt,"receipts").add(Map.of("id",1));
        assertThrows(ResponseStatusException.class,()->validate(receipt));
    }
    private Map<String,Object> core(){
        var data=fixture();data.put("profile",Map.of("email","demo@example.invalid","ledger_currency","INR",
                "name","Demo owner","reimbursement_mode","CASH_BASED","hide_balances",false));
        rows(data,"accounts").add(new LinkedHashMap<>(Map.of("id",1,"name","Demo bank","type","BANK","archived",false,
                "opening_balance","100.00","balance","90.00","currency","INR")));
        rows(data,"categories").add(new LinkedHashMap<>(Map.of("id",2,"name","Food","type","EXPENSE","archived",false)));
        rows(data,"transactions").add(new LinkedHashMap<>(Map.of("id",3,"type","EXPENSE","amount","12.50",
                "source_account_id",1,"category_id",2,"payment_source","MANUAL","revision",0,
                "occurred_at","2026-12-29T00:00:00Z","created_at","2026-12-29T00:00:00Z")));
        rows(data,"refunds").add(new LinkedHashMap<>(Map.of("id",4,"original_transaction_id",3,"account_id",1,
                "amount","2.50","created_at","2026-12-29T00:00:00Z")));
        rows(data,"budgets").add(new LinkedHashMap<>(Map.of("id",5,"category_id",2,"limit_amount","50.00",
                "planned_amount","0.00","budget_year",2026,"budget_month",12,"rollover_mode","NONE")));
        return data;
    }
    private void restorable(Map<String,Object> data){BackupRestoreService.validateRestorable(json.readTree(json.writeValueAsString(data)));}
    @Test void coreLedgerBalanceAndRelationsAreCheckedBeforeRestore(){
        var valid=core();assertDoesNotThrow(()->restorable(valid));
        var wrongBalance=core();rows(wrongBalance,"accounts").get(0).put("balance","100.00");
        assertThrows(ResponseStatusException.class,()->restorable(wrongBalance));
        var excessRefund=core();rows(excessRefund,"refunds").get(0).put("amount","13.00");
        assertThrows(ResponseStatusException.class,()->restorable(excessRefund));
        var wrongCurrency=core();rows(wrongCurrency,"accounts").get(0).put("currency","USD");
        assertThrows(ResponseStatusException.class,()->restorable(wrongCurrency));
        var wrongCategory=core();rows(wrongCategory,"categories").get(0).put("type","INCOME");
        assertThrows(ResponseStatusException.class,()->restorable(wrongCategory));
        var impossibleDate=core();rows(impossibleDate,"transactions").get(0).put("created_at","+10000-01-01T00:00:00Z");
        assertThrows(ResponseStatusException.class,()->restorable(impossibleDate));
        var unsupported=core();rows(unsupported,"friends").add(Map.of("id",10,"name","Fictional friend"));
        assertThrows(ResponseStatusException.class,()->restorable(unsupported));
    }
    private Map<String,Object> linked(){
        var data=core();rows(data,"accounts").get(0).put("balance","82.00");
        rows(data,"loans").add(new LinkedHashMap<>(Map.of("id",6,"opening_account_id",1,"direction","LENT",
                "party","Fictional friend","principal","10.00","outstanding","6.00","currency","INR",
                "created_at","2026-12-29T00:00:00Z")));
        rows(data,"loanEvents").add(new LinkedHashMap<>(Map.of("id",7,"loan_id",6,"account_id",1,"kind","OPEN",
                "amount","10.00","account_delta","-10.00","balance_after","80.00",
                "created_at","2026-12-29T01:00:00Z")));
        rows(data,"loanEvents").add(new LinkedHashMap<>(Map.of("id",8,"loan_id",6,"account_id",1,"kind","REPAY",
                "amount","4.00","account_delta","4.00","balance_after","84.00",
                "created_at","2026-12-29T02:00:00Z")));
        rows(data,"reconciliations").add(new LinkedHashMap<>(Map.of("id",9,"account_id",1,
                "before_balance","84.00","after_balance","82.00","created_at","2026-12-29T03:00:00Z")));
        rows(data,"savingsGoals").add(new LinkedHashMap<>(Map.of("id",10,"account_id",1,"name","Fictional goal",
                "target_amount","200.00","archived",false,"created_at","2026-12-29T04:00:00Z")));
        return data;
    }
    @Test void linkedLoanGoalAndReconciliationMustBalanceAndMatchParent(){
        assertDoesNotThrow(()->restorable(linked()));
        var wrongDelta=linked();rows(wrongDelta,"loanEvents").get(1).put("account_delta","5.00");
        assertThrows(ResponseStatusException.class,()->restorable(wrongDelta));
        var wrongPrincipal=linked();rows(wrongPrincipal,"loans").get(0).put("outstanding","7.00");
        assertThrows(ResponseStatusException.class,()->restorable(wrongPrincipal));
        var duplicateOpen=linked();rows(duplicateOpen,"loanEvents").get(1).put("kind","OPEN");
        assertThrows(ResponseStatusException.class,()->restorable(duplicateOpen));
        var prematureRepayment=linked();rows(prematureRepayment,"loanEvents").get(0).put("kind","REPAY");
        assertThrows(ResponseStatusException.class,()->restorable(prematureRepayment));
        var wrongBalance=linked();rows(wrongBalance,"reconciliations").get(0).put("after_balance","81.00");
        assertThrows(ResponseStatusException.class,()->restorable(wrongBalance));
        var duplicateGoal=linked();rows(duplicateGoal,"savingsGoals").add(new LinkedHashMap<>(rows(duplicateGoal,"savingsGoals").get(0)));
        rows(duplicateGoal,"savingsGoals").get(1).put("id",11);
        assertThrows(ResponseStatusException.class,()->restorable(duplicateGoal));
        var brokenLink=linked();rows(brokenLink,"reconciliations").get(0).put("account_id",999);
        assertThrows(ResponseStatusException.class,()->restorable(brokenLink));
        var unknownSection=linked();unknownSection.put("futureFinancialRecords",List.of(Map.of("id",12)));
        assertThrows(ResponseStatusException.class,()->restorable(unknownSection));
        var unknownField=linked();rows(unknownField,"loans").get(0).put("interest_due","9.00");
        assertThrows(ResponseStatusException.class,()->restorable(unknownField));
    }
    @Test void currencyTransferMustRetainExactRateFeeCurrenciesAndBalance(){
        var valid=core();rows(valid,"accounts").get(0).put("balance","69.00");
        rows(valid,"accounts").add(new LinkedHashMap<>(Map.of("id",6,"name","Foreign bank","type","BANK",
                "archived",false,"opening_balance","50.00","balance","60.00","currency","USD")));
        rows(valid,"currencyTransfers").add(new LinkedHashMap<>(Map.ofEntries(Map.entry("id",7),Map.entry("source_account_id",1),
                Map.entry("destination_account_id",6),Map.entry("source_currency","INR"),Map.entry("destination_currency","USD"),
                Map.entry("source_amount","20.00"),Map.entry("destination_amount","10.00"),Map.entry("rate","0.5"),
                Map.entry("source_fee","1.00"),Map.entry("rate_source","MANUAL"),Map.entry("created_at","2026-12-29T00:00:00Z"))));
        assertDoesNotThrow(()->restorable(valid));
        var wrongRate=valid;rows(wrongRate,"currencyTransfers").get(0).put("rate","0.6");
        assertThrows(ResponseStatusException.class,()->restorable(wrongRate));
        var wrongCurrency=core();rows(wrongCurrency,"accounts").get(0).put("balance","69.00");
        rows(wrongCurrency,"accounts").add(new LinkedHashMap<>(Map.of("id",6,"name","Foreign bank","type","BANK",
                "archived",false,"opening_balance","50.00","balance","60.00","currency","USD")));
        rows(wrongCurrency,"currencyTransfers").add(new LinkedHashMap<>(rows(valid,"currencyTransfers").get(0)));
        rows(wrongCurrency,"currencyTransfers").get(0).put("rate","0.5");
        rows(wrongCurrency,"currencyTransfers").get(0).put("destination_currency","EUR");
        assertThrows(ResponseStatusException.class,()->restorable(wrongCurrency));
    }
    @Test void recurringPlanAndOccurrenceMustLinkToMatchingRecordedTransaction(){
        var valid=core();rows(valid,"recurringPlans").add(new LinkedHashMap<>(Map.ofEntries(Map.entry("id",6),Map.entry("title","Fictional food"),
                Map.entry("type","EXPENSE"),Map.entry("amount","12.50"),Map.entry("source_id",1),Map.entry("category_id",2),
                Map.entry("first_date","2026-12-29"),Map.entry("next_date","2026-12-30"),Map.entry("frequency","DAILY"),
                Map.entry("reminder_days",1),Map.entry("auto_post",false),Map.entry("paused",false))));
        rows(valid,"recurringOccurrences").add(new LinkedHashMap<>(Map.of("plan_id",6,"due_date","2026-12-29",
                "action","RECORD","transaction_id",3)));
        assertDoesNotThrow(()->restorable(valid));
        rows(valid,"recurringOccurrences").get(0).put("action","SKIP");
        assertThrows(ResponseStatusException.class,()->restorable(valid));
    }
    @Test void receiptAndStatementMarkerRequireOwnedValidTransactionLinks() throws Exception {
        var valid=core();var png=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1,1,BufferedImage.TYPE_INT_RGB),"png",png);
        rows(valid,"receipts").add(new LinkedHashMap<>(Map.of("id",6,"transaction_id",3,
                "media_type","image/png","image",java.util.Base64.getEncoder().encodeToString(png.toByteArray()))));
        rows(valid,"statementPostedRows").add(new LinkedHashMap<>(Map.of("account_id",1,"row_hash","a".repeat(64),
                "transaction_id",3,"created_at","2026-12-29T00:00:00Z")));
        assertDoesNotThrow(()->restorable(valid));
        rows(valid,"statementPostedRows").get(0).put("row_hash","bad");
        assertThrows(ResponseStatusException.class,()->restorable(valid));
        rows(valid,"statementPostedRows").get(0).put("row_hash","a".repeat(64));
        rows(valid,"receipts").get(0).put("image","not valid base64");
        assertThrows(ResponseStatusException.class,()->restorable(valid));
    }
}
