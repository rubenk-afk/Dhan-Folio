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
}
