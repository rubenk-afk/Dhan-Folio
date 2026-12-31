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
            "groupSettlements","upiReviews","receipts","statementPostedRows","valuationRates"};
    private Map<String,Object> fixture(){Map<String,Object> data=new LinkedHashMap<>();
        data.put("format","dhan-folio-user-export");data.put("version",4);
        data.put("profile",Map.of("email","demo@example.invalid"));data.put("exportedAt","2026-12-29T00:00:00Z");
        for(String section:SECTIONS)data.put(section,new ArrayList<Map<String,Object>>());
        return data;
    }
    private Map<String,Integer> validate(Map<String,Object> data){return EncryptedBackupService.validate(json.readTree(json.writeValueAsString(data)));}
    @SuppressWarnings("unchecked") private static List<Map<String,Object>> rows(Map<String,Object> data,String section){
        return (List<Map<String,Object>>)data.get(section);
    }
    private static Map<String,Object> copy(Map<String,Object> data){
        Map<String,Object> result=new LinkedHashMap<>(data);
        for(String section:SECTIONS){
            List<Map<String,Object>> items=new ArrayList<>();
            for(var row:rows(data,section))items.add(new LinkedHashMap<>(row));
            result.put(section,items);
        }
        return result;
    }
    @Test void validEmptySnapshotHasAllSections(){assertEquals(22,validate(fixture()).size());
        var previous=fixture();previous.put("version",2);assertEquals(22,validate(previous).size());
        assertThrows(ResponseStatusException.class,()->restorable(coreWithVersion(2)));
        assertThrows(ResponseStatusException.class,()->restorable(coreWithVersion(3)));
        var legacy=fixture();legacy.put("version",1);legacy.remove("statementPostedRows");
        assertEquals(22,validate(legacy).size());
        rows(legacy,"accounts").add(Map.of("id",1));
        assertThrows(ResponseStatusException.class,()->restorable(legacy));
    }
    private Map<String,Object> coreWithVersion(int version){var data=core();data.put("version",version);return data;}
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
    @Test void reviewedStatementMatchKindSurvivesRestoreAndRejectsInvalidLinks(){
        var data=core();data.put("version",13);
        for(var entry:rows(data,"transactions"))for(String field:List.of("native_amount","native_currency","ledger_per_native","conversion_date"))
            entry.put(field,null);
        rows(data,"refunds").get(0).put("native_amount",null);
        rows(data,"statementPostedRows").add(new LinkedHashMap<>(Map.of("account_id",1,
                "row_hash","a".repeat(64),"transaction_id",3,"match_kind","MATCHED",
                "created_at","2026-12-29T02:00:00Z")));
        assertDoesNotThrow(()->restorable(data));
        var missing=copy(data);rows(missing,"statementPostedRows").get(0).remove("match_kind");
        assertThrows(ResponseStatusException.class,()->restorable(missing));
        var unknown=copy(data);rows(unknown,"statementPostedRows").get(0).put("match_kind","OTHER");
        assertThrows(ResponseStatusException.class,()->restorable(unknown));
        var duplicate=copy(data);rows(duplicate,"statementPostedRows").add(new LinkedHashMap<>(Map.of(
                "account_id",1,"row_hash","b".repeat(64),"transaction_id",3,"match_kind","MATCHED",
                "created_at","2026-12-29T02:00:00Z")));
        assertThrows(ResponseStatusException.class,()->restorable(duplicate));
        var older=copy(data);older.put("version",12);rows(older,"statementPostedRows").get(0).remove("match_kind");
        assertDoesNotThrow(()->restorable(older));
    }
    @Test void unlinkedStatementHistoryRestoresOnlyWithReviewedAuditFields(){
        var data=core();data.put("version",14);
        for(var entry:rows(data,"transactions"))for(String field:List.of("native_amount","native_currency","ledger_per_native","conversion_date"))
            entry.put(field,null);
        rows(data,"refunds").get(0).put("native_amount",null);
        var row=new LinkedHashMap<String,Object>(Map.of("account_id",1,"row_hash","c".repeat(64),
                "transaction_id",3,"created_at","2026-12-29T01:00:00Z","match_kind","UNLINKED",
                "unlinked_at","2026-12-29T02:00:00Z","unlink_revision",0,
                "unlink_request_id","11111111-1111-4111-8111-111111111111","unlink_note","Wrong match"));
        rows(data,"statementPostedRows").add(row);
        assertDoesNotThrow(()->restorable(data));
        var noReason=copy(data);rows(noReason,"statementPostedRows").get(0).put("unlink_note",null);
        assertThrows(ResponseStatusException.class,()->restorable(noReason));
        var wrongId=copy(data);rows(wrongId,"statementPostedRows").get(0).put("unlink_request_id","not-a-uuid");
        assertThrows(ResponseStatusException.class,()->restorable(wrongId));
        var reversedTime=copy(data);rows(reversedTime,"statementPostedRows").get(0).put("unlinked_at","2026-12-28T02:00:00Z");
        assertThrows(ResponseStatusException.class,()->restorable(reversedTime));
        var activeWithHistory=copy(data);rows(activeWithHistory,"statementPostedRows").get(0).put("match_kind","MATCHED");
        assertThrows(ResponseStatusException.class,()->restorable(activeWithHistory));
        var old=copy(data);old.put("version",13);
        assertThrows(ResponseStatusException.class,()->restorable(old));
    }
    @Test void manualValuationRatesRequireVersionSevenValidPairAndDate(){
        var valid=core();valid.put("version",7);
        rows(valid,"valuationRates").add(new LinkedHashMap<>(Map.of("id",60,"currency","USD",
                "ledger_currency","INR","ledger_per_unit","83.123456789012",
                "rate_date",java.time.LocalDate.now(ValuationRateService.ZONE).toString(),
                "created_at",java.time.Instant.now().toString())));
        assertDoesNotThrow(()->restorable(valid));
        var old=copy(valid);old.put("version",6);
        assertThrows(ResponseStatusException.class,()->restorable(old));
        var wrongPair=copy(valid);rows(wrongPair,"valuationRates").get(0).put("ledger_currency","EUR");
        assertThrows(ResponseStatusException.class,()->restorable(wrongPair));
        var zero=copy(valid);rows(zero,"valuationRates").get(0).put("ledger_per_unit","0");
        assertThrows(ResponseStatusException.class,()->restorable(zero));
        var future=copy(valid);rows(future,"valuationRates").get(0).put("rate_date","2100-01-01");
        assertThrows(ResponseStatusException.class,()->restorable(future));
        var missing=copy(valid);missing.remove("valuationRates");
        assertThrows(ResponseStatusException.class,()->restorable(missing));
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
    @Test void interestRestoresAsCashMovementWithoutReducingPrincipal(){
        var valid=linked();
        rows(valid,"reconciliations").get(0).put("before_balance","86.00");
        rows(valid,"reconciliations").get(0).put("after_balance","82.00");
        rows(valid,"loanEvents").add(new LinkedHashMap<>(Map.of("id",11,"loan_id",6,"account_id",1,"kind","INTEREST",
                "amount","2.00","account_delta","2.00","balance_after","86.00",
                "created_at","2026-12-29T02:30:00Z")));
        assertDoesNotThrow(()->restorable(valid));
        var wrongDelta=linked();rows(wrongDelta,"loanEvents").add(new LinkedHashMap<>(rows(valid,"loanEvents").get(2)));
        rows(wrongDelta,"loanEvents").get(2).put("account_delta","-2.00");
        assertThrows(ResponseStatusException.class,()->restorable(wrongDelta));
        var beforeOpen=linked();rows(beforeOpen,"loanEvents").get(0).put("kind","INTEREST");
        assertThrows(ResponseStatusException.class,()->restorable(beforeOpen));
    }
    @Test void reviewedLoanReversalRequiresEarlierOwnedUnreversedMatchingEvent(){
        var valid=linked();valid.put("version",6);
        rows(valid,"loanEvents").forEach(row->row.put("reverses_event_id",null));
        rows(valid,"loanEvents").add(new LinkedHashMap<>(Map.of("id",11,"loan_id",6,"account_id",1,"kind","INTEREST",
                "amount","2.00","account_delta","2.00","balance_after","86.00",
                "created_at","2026-12-29T02:30:00Z")));
        rows(valid,"loanEvents").get(2).put("reverses_event_id",null);
        rows(valid,"loanEvents").add(new LinkedHashMap<>(Map.of("id",12,"loan_id",6,"account_id",1,"kind","REVERSAL",
                "amount","2.00","account_delta","-2.00","balance_after","84.00","reverses_event_id",11,
                "created_at","2026-12-29T02:40:00Z")));
        assertDoesNotThrow(()->restorable(valid));
        var wrongTarget=copy(valid);rows(wrongTarget,"loanEvents").get(3).put("reverses_event_id",8);
        assertThrows(ResponseStatusException.class,()->restorable(wrongTarget));
        var wrongAmount=copy(valid);rows(wrongAmount,"loanEvents").get(3).put("amount","3.00");
        assertThrows(ResponseStatusException.class,()->restorable(wrongAmount));
        var wrongAccount=copy(valid);rows(wrongAccount,"loanEvents").get(3).put("account_id",999);
        assertThrows(ResponseStatusException.class,()->restorable(wrongAccount));
        var legacy=copy(valid);legacy.put("version",5);
        assertThrows(ResponseStatusException.class,()->restorable(legacy));
    }
    @Test void cancelledOpeningBackupRequiresSoleOpeningAndExactOppositeMovement(){
        var data=core();data.put("version",11);
        for(var row:rows(data,"transactions"))for(String field:List.of("native_amount","native_currency","ledger_per_native","conversion_date"))row.put(field,null);
        rows(data,"refunds").getFirst().put("native_amount",null);
        rows(data,"loans").add(new LinkedHashMap<>(Map.of("id",60,"opening_account_id",1,
                "direction","LENT","party","Fictional loan","principal","10.00","outstanding","0.00",
                "currency","INR","created_at","2026-12-29T01:00:00Z")));
        rows(data,"loanEvents").add(new LinkedHashMap<>(Map.of("id",61,"loan_id",60,"account_id",1,
                "kind","OPEN","amount","10.00","account_delta","-10.00","balance_after","80.00",
                "created_at","2026-12-29T01:00:00Z")));
        rows(data,"loanEvents").getFirst().put("reverses_event_id",null);
        rows(data,"loanEvents").add(new LinkedHashMap<>(Map.of("id",62,"loan_id",60,"account_id",1,
                "kind","REVERSAL","amount","10.00","account_delta","10.00","balance_after","90.00",
                "reverses_event_id",61,"created_at","2026-12-29T02:00:00Z")));
        assertDoesNotThrow(()->restorable(data));
        var legacy=copy(data);legacy.put("version",10);
        assertThrows(ResponseStatusException.class,()->restorable(legacy));
        var wrong=copy(data);rows(wrong,"loanEvents").get(1).put("account_delta","9.00");
        assertThrows(ResponseStatusException.class,()->restorable(wrong));
        var later=copy(data);rows(later,"loanEvents").add(new LinkedHashMap<>(Map.of("id",63,"loan_id",60,"account_id",1,
                "kind","INTEREST","amount","1.00","account_delta","1.00","balance_after","91.00",
                "created_at","2026-12-29T03:00:00Z")));
        assertThrows(ResponseStatusException.class,()->restorable(later));
    }
    @Test void olderLoanRepaymentReversalRestoresWithoutDroppingLaterInterest(){
        var valid=linked();valid.put("version",6);
        rows(valid,"loanEvents").forEach(row->row.put("reverses_event_id",null));
        rows(valid,"loanEvents").add(new LinkedHashMap<>(Map.of("id",11,"loan_id",6,"account_id",1,"kind","INTEREST",
                "amount","2.00","account_delta","2.00","balance_after","86.00",
                "created_at","2026-12-29T02:30:00Z")));
        rows(valid,"loanEvents").get(2).put("reverses_event_id",null);
        rows(valid,"loanEvents").add(new LinkedHashMap<>(Map.of("id",12,"loan_id",6,"account_id",1,"kind","REVERSAL",
                "amount","4.00","account_delta","-4.00","balance_after","80.00","reverses_event_id",8,
                "created_at","2026-12-29T04:00:00Z")));
        rows(valid,"accounts").get(0).put("balance","80.00");
        rows(valid,"loans").get(0).put("outstanding","10.00");
        assertDoesNotThrow(()->restorable(valid));
        var duplicate=copy(valid);rows(duplicate,"loanEvents").add(new LinkedHashMap<>(Map.of("id",13,"loan_id",6,
                "account_id",1,"kind","REVERSAL","amount","4.00","account_delta","-4.00",
                "balance_after","76.00","reverses_event_id",8,"created_at","2026-12-29T04:30:00Z")));
        assertThrows(ResponseStatusException.class,()->restorable(duplicate));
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
    @Test void recurringSuccessorRequiresPausedPredecessorAndValidNonoverlappingLink(){
        var valid=core();valid.put("version",12);
        for(var row:rows(valid,"transactions"))for(String field:List.of("native_amount","native_currency","ledger_per_native","conversion_date"))row.put(field,null);
        rows(valid,"refunds").getFirst().put("native_amount",null);
        var old=new LinkedHashMap<String,Object>(Map.ofEntries(Map.entry("id",6),Map.entry("title","Old fictional bill"),
                Map.entry("type","EXPENSE"),Map.entry("amount","2.00"),Map.entry("source_id",1),
                Map.entry("first_date","2026-12-29"),Map.entry("next_date","2026-12-30"),
                Map.entry("frequency","DAILY"),Map.entry("reminder_days",0),Map.entry("auto_post",false),Map.entry("paused",true)));
        var next=new LinkedHashMap<String,Object>(old);next.put("id",7);next.put("title","New fictional bill");
        next.put("first_date","2026-12-30");next.put("replaces_plan_id",6);
        rows(valid,"recurringPlans").add(old);rows(valid,"recurringPlans").add(next);
        rows(valid,"recurringOccurrences").add(new LinkedHashMap<>(Map.of("plan_id",6,"due_date","2026-12-29","action","SKIP")));
        assertDoesNotThrow(()->restorable(valid));
        next.put("first_date","2026-12-29");assertThrows(ResponseStatusException.class,()->restorable(valid));
        next.put("first_date","2026-12-30");old.put("paused",false);
        assertThrows(ResponseStatusException.class,()->restorable(valid));
        old.put("paused",true);next.put("replaces_plan_id",7);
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
    private Map<String,Object> groupHistory(){
        var data=core();String when="2026-12-29T00:00:00Z";
        rows(data,"friends").add(new LinkedHashMap<>(Map.of("id",11,"name","Fictional friend","archived",false,
                "created_at",when,"updated_at",when)));
        rows(data,"groups").add(new LinkedHashMap<>(Map.of("id",12,"name","Fictional group","archived",false,
                "created_at",when,"updated_at",when)));
        rows(data,"groupMembers").add(new LinkedHashMap<>(Map.of("id",13,"group_id",12,"friend_id",11,
                "active",true,"joined_at",when)));
        rows(data,"sharedExpenses").add(new LinkedHashMap<>(Map.ofEntries(Map.entry("id",14),Map.entry("group_id",12),
                Map.entry("title","Fictional meal"),Map.entry("amount","12.50"),Map.entry("spent_at",when),
                Map.entry("source_transaction_id",3),Map.entry("category_id",2),Map.entry("split_mode","EXACT"),
                Map.entry("voided",false),Map.entry("created_at",when),Map.entry("updated_at",when))));
        rows(data,"sharedSplits").add(new LinkedHashMap<>(Map.of("id",15,"shared_expense_id",14,
                "participant_key","OWNER","amount","2.50","created_at",when)));
        rows(data,"sharedSplits").add(new LinkedHashMap<>(Map.of("id",16,"shared_expense_id",14,
                "friend_id",11,"participant_key","FRIEND:11","amount","10.00","created_at",when)));
        rows(data,"groupSettlements").add(new LinkedHashMap<>(Map.of("id",17,"group_id",12,
                "from_friend_id",11,"amount","4.00","settled_at",when,"voided",false,"created_at",when)));
        return data;
    }
    @Test void sharedHistoryRequiresValidMembersSharesAndOutstandingDebt(){
        assertDoesNotThrow(()->restorable(groupHistory()));
        var wrongSum=groupHistory();rows(wrongSum,"sharedSplits").get(1).put("amount","11.00");
        assertThrows(ResponseStatusException.class,()->restorable(wrongSum));
        var wrongKey=groupHistory();rows(wrongKey,"sharedSplits").get(1).put("participant_key","FRIEND:99");
        assertThrows(ResponseStatusException.class,()->restorable(wrongKey));
        var overpaid=groupHistory();rows(overpaid,"groupSettlements").get(0).put("amount","11.00");
        assertThrows(ResponseStatusException.class,()->restorable(overpaid));
        var otherGroup=groupHistory();rows(otherGroup,"groupMembers").get(0).put("group_id",999);
        assertThrows(ResponseStatusException.class,()->restorable(otherGroup));
        var missingSource=groupHistory();rows(missingSource,"sharedExpenses").get(0).put("source_transaction_id",999);
        assertThrows(ResponseStatusException.class,()->restorable(missingSource));
    }
    private Map<String,Object> matchedCashHistory(){
        var data=groupHistory();data.put("version",5);
        rows(data,"accounts").get(0).put("balance","94.00");
        rows(data,"transactions").add(new LinkedHashMap<>(Map.of("id",18,"type","INCOME","amount","4.00",
                "destination_account_id",1,"payment_source","MANUAL","revision",0,
                "occurred_at","2026-12-29T00:00:00Z","created_at","2026-12-29T00:00:00Z")));
        rows(data,"groupSettlements").get(0).put("linked_transaction_id",18);
        return data;
    }
    @Test void matchedCashBackupRequiresAnOwnedUnlinkedManualEntryOfTheRightDirection(){
        assertDoesNotThrow(()->restorable(matchedCashHistory()));
        var wrongType=matchedCashHistory();rows(wrongType,"transactions").get(1).put("type","EXPENSE");
        assertThrows(ResponseStatusException.class,()->restorable(wrongType));
        var wrongAmount=matchedCashHistory();rows(wrongAmount,"groupSettlements").get(0).put("amount","5.00");
        assertThrows(ResponseStatusException.class,()->restorable(wrongAmount));
        var missing=matchedCashHistory();rows(missing,"groupSettlements").get(0).remove("linked_transaction_id");
        assertThrows(ResponseStatusException.class,()->restorable(missing));
        var voided=matchedCashHistory();rows(voided,"groupSettlements").get(0).put("voided",true);
        assertThrows(ResponseStatusException.class,()->restorable(voided));
        var categorized=matchedCashHistory();rows(categorized,"transactions").get(1).put("category_id",2);
        assertThrows(ResponseStatusException.class,()->restorable(categorized));
    }
    @Test void confirmedUpiCashMatchRestoresOnlyWithExactSettlementAndReview(){
        var data=matchedCashHistory();data.put("version",12);
        rows(data,"transactions").get(1).put("payment_source","UPI");
        for(var row:rows(data,"transactions"))for(String field:List.of("native_amount","native_currency","ledger_per_native","conversion_date"))
            row.put(field,null);
        rows(data,"refunds").get(0).put("native_amount",null);
        var review=new LinkedHashMap<String,Object>(Map.ofEntries(Map.entry("id",22),
                Map.entry("client_event_id","11111111-1111-4111-8111-111111111111"),
                Map.entry("amount","4.00"),Map.entry("direction","CREDIT"),
                Map.entry("occurred_at","2026-12-29T00:00:00Z"),Map.entry("received_at","2026-12-29T00:01:00Z"),
                Map.entry("status","CONFIRMED"),Map.entry("reviewed_at","2026-12-29T00:02:00Z"),
                Map.entry("linked_transaction_id",18),Map.entry("source_package","fictional.app")));
        review.put("confirmed_reference_id",null);rows(data,"upiReviews").add(review);
        assertDoesNotThrow(()->restorable(data));
        var noReview=copy(data);rows(noReview,"upiReviews").clear();
        assertThrows(ResponseStatusException.class,()->restorable(noReview));
        var partial=copy(data);rows(partial,"groupSettlements").get(0).put("amount","3.00");
        assertThrows(ResponseStatusException.class,()->restorable(partial));
        var duplicate=copy(data);rows(duplicate,"groupSettlements").add(new LinkedHashMap<>(Map.of(
                "id",20,"group_id",12,"from_friend_id",11,"amount","1.00","linked_transaction_id",18,
                "settled_at","2026-12-29T00:00:00Z","voided",false,"created_at","2026-12-29T00:00:00Z")));
        assertThrows(ResponseStatusException.class,()->restorable(duplicate));
    }
    @Test void partialCashHistoryRestoresAsDistinctExactMatches(){
        var data=matchedCashHistory();String when="2026-12-29T00:00:00Z";
        rows(data,"accounts").get(0).put("balance","97.00");
        rows(data,"transactions").add(new LinkedHashMap<>(Map.of("id",19,"type","INCOME","amount","3.00",
                "destination_account_id",1,"payment_source","MANUAL","revision",0,
                "occurred_at",when,"created_at",when)));
        rows(data,"groupSettlements").add(new LinkedHashMap<>(Map.of("id",20,"group_id",12,
                "from_friend_id",11,"amount","3.00","linked_transaction_id",19,
                "settled_at",when,"voided",false,"created_at",when)));
        assertDoesNotThrow(()->restorable(data));
        var duplicate=copy(data);rows(duplicate,"groupSettlements").get(1).put("linked_transaction_id",18);
        assertThrows(ResponseStatusException.class,()->restorable(duplicate));
        var overpaid=copy(data);rows(overpaid,"groupSettlements").get(1).put("amount","7.00");
        assertThrows(ResponseStatusException.class,()->restorable(overpaid));
    }
    @Test void versionTenAllowsReviewedSplitCashOnlyWithinItsExactMovement(){
        var data=matchedCashHistory();data.put("version",10);
        rows(data,"accounts").get(0).put("balance","97.00");
        rows(data,"transactions").get(1).put("amount","7.00");
        for(var row:rows(data,"transactions"))for(String field:List.of("native_amount","native_currency","ledger_per_native","conversion_date"))
            row.put(field,null);
        rows(data,"refunds").get(0).put("native_amount",null);
        String when="2026-12-29T00:00:00Z";
        rows(data,"groupSettlements").add(new LinkedHashMap<>(Map.of("id",20,"group_id",12,
                "from_friend_id",11,"amount","3.00","linked_transaction_id",18,
                "settled_at",when,"voided",false,"created_at",when)));
        assertDoesNotThrow(()->restorable(data));
        var over=copy(data);rows(over,"groupSettlements").get(1).put("amount","4.00");
        assertThrows(ResponseStatusException.class,()->restorable(over));
        var older=copy(data);older.put("version",9);
        assertThrows(ResponseStatusException.class,()->restorable(older));
        var wrongDirection=copy(data);rows(wrongDirection,"groupSettlements").get(1).remove("from_friend_id");
        rows(wrongDirection,"groupSettlements").get(1).put("to_friend_id",11);
        assertThrows(ResponseStatusException.class,()->restorable(wrongDirection));
    }
    private Map<String,Object> upiHistory(){
        var data=core();rows(data,"accounts").get(0).put("balance","85.00");
        rows(data,"transactions").add(new LinkedHashMap<>(Map.of("id",21,"type","EXPENSE","amount","5.00",
                "source_account_id",1,"payment_source","UPI","revision",0,
                "occurred_at","2026-12-29T01:00:00Z","created_at","2026-12-29T01:00:00Z")));
        rows(data,"upiReviews").add(new LinkedHashMap<>(Map.ofEntries(Map.entry("id",22),
                Map.entry("client_event_id","11111111-1111-4111-8111-111111111111"),Map.entry("amount","5.00"),
                Map.entry("direction","DEBIT"),Map.entry("occurred_at","2026-12-29T01:00:00Z"),
                Map.entry("received_at","2026-12-29T01:01:00Z"),Map.entry("reference_id","TEST123"),
                Map.entry("confirmed_reference_id","TEST123"),Map.entry("status","CONFIRMED"),
                Map.entry("reviewed_at","2026-12-29T01:02:00Z"),Map.entry("linked_transaction_id",21),
                Map.entry("source_package","fictional.app"))));
        var possible=new LinkedHashMap<String,Object>(Map.ofEntries(Map.entry("id",23),
                Map.entry("client_event_id","22222222-2222-4222-8222-222222222222"),Map.entry("amount","5.00"),
                Map.entry("direction","DEBIT"),Map.entry("occurred_at","2026-12-29T01:00:00Z"),
                Map.entry("received_at","2026-12-29T01:03:00Z"),Map.entry("status","POSSIBLE_DUPLICATE"),
                Map.entry("possible_duplicate_of_capture_id",22),Map.entry("source_package","fictional.app")));
        possible.put("confirmed_reference_id",null);rows(data,"upiReviews").add(possible);
        return data;
    }
    @Test void upiRestoreRequiresOriginalEventIdsAndConfirmedTransactionLinks(){
        assertDoesNotThrow(()->restorable(upiHistory()));
        var old=upiHistory();old.put("version",3);
        assertThrows(ResponseStatusException.class,()->restorable(old));
        var sameEvent=upiHistory();rows(sameEvent,"upiReviews").get(1).put("client_event_id","11111111-1111-4111-8111-111111111111");
        assertThrows(ResponseStatusException.class,()->restorable(sameEvent));
        var brokenLink=upiHistory();rows(brokenLink,"upiReviews").get(0).put("linked_transaction_id",999);
        assertThrows(ResponseStatusException.class,()->restorable(brokenLink));
        var wrongReference=upiHistory();rows(wrongReference,"upiReviews").get(0).put("confirmed_reference_id","OTHER");
        assertThrows(ResponseStatusException.class,()->restorable(wrongReference));
        var missingCapture=upiHistory();rows(missingCapture,"upiReviews").clear();
        assertThrows(ResponseStatusException.class,()->restorable(missingCapture));
    }
}
