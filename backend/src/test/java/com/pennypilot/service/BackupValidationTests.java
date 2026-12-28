package com.pennypilot.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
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
            "groupSettlements","upiReviews","receipts"};
    private Map<String,Object> fixture(){Map<String,Object> data=new LinkedHashMap<>();
        data.put("format","dhan-folio-user-export");data.put("version",1);
        data.put("profile",Map.of("email","demo@example.invalid"));data.put("exportedAt","2026-12-29T00:00:00Z");
        for(String section:SECTIONS)data.put(section,new ArrayList<Map<String,Object>>());
        return data;
    }
    private Map<String,Integer> validate(Map<String,Object> data){return EncryptedBackupService.validate(json.readTree(json.writeValueAsString(data)));}
    @SuppressWarnings("unchecked") private static List<Map<String,Object>> rows(Map<String,Object> data,String section){
        return (List<Map<String,Object>>)data.get(section);
    }
    @Test void validEmptySnapshotHasAllSections(){assertEquals(20,validate(fixture()).size());}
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
}
