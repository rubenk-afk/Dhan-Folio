package com.pennypilot.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;

/** Restores supported linked ledger records into an empty account. Every other populated section fails closed. */
@Service
public class BackupRestoreService {
    private static final Set<String> SUPPORTED=Set.of("accounts","categories","transactions","refunds","budgets",
            "reconciliations","loans","loanEvents","savingsGoals","currencyTransfers","recurringPlans",
            "recurringOccurrences","friends","groups","groupMembers","sharedExpenses","sharedSplits",
            "groupSettlements","upiReviews","receipts","statementPostedRows","statementRelinks","valuationRates");
    private static final String[] SECTIONS={"accounts","categories","transactions","refunds","budgets",
            "reconciliations","loans","loanEvents","savingsGoals","currencyTransfers","recurringPlans",
            "recurringOccurrences","friends","groups","groupMembers","sharedExpenses","sharedSplits",
            "groupSettlements","upiReviews","receipts","statementPostedRows","statementRelinks","valuationRates"};
    private static final Set<String> CURRENCIES=Set.of("INR","USD","EUR","GBP","AED");
    private static final Map<String,Set<String>> RESTORED_FIELDS=Map.ofEntries(
            Map.entry("accounts",Set.of("id","name","type","archived","balance","opening_balance","currency","provider","created_at")),
            Map.entry("categories",Set.of("id","name","type","archived")),
            Map.entry("transactions",Set.of("id","type","amount","native_amount","native_currency","ledger_per_native","conversion_date","category_id","source_account_id","destination_account_id",
                    "description","merchant","note","payment_source","occurred_at","created_at","revision","deleted_at")),
            Map.entry("refunds",Set.of("id","original_transaction_id","account_id","amount","native_amount","reason","created_at")),
            Map.entry("budgets",Set.of("id","category_id","limit_amount","budget_year","budget_month","rollover_mode",
                    "period_start","period_end","planned_amount")),
            Map.entry("reconciliations",Set.of("id","account_id","before_balance","after_balance","note","created_at")),
            Map.entry("loans",Set.of("id","opening_account_id","direction","party","principal","outstanding","currency","created_at")),
            Map.entry("loanEvents",Set.of("id","loan_id","account_id","kind","amount","account_delta","balance_after","reverses_event_id","created_at")),
            Map.entry("savingsGoals",Set.of("id","account_id","name","target_amount","archived","created_at")),
            Map.entry("currencyTransfers",Set.of("id","source_account_id","destination_account_id","source_currency",
                    "destination_currency","source_amount","destination_amount","rate","source_fee","rate_source","created_at")),
            Map.entry("valuationRates",Set.of("id","currency","ledger_currency","ledger_per_unit","rate_date","created_at")),
            Map.entry("recurringPlans",Set.of("id","title","type","amount","source_id","destination_id","category_id",
                    "first_date","next_date","frequency","reminder_days","auto_post","paused","last_error","replaces_plan_id")),
            Map.entry("recurringOccurrences",Set.of("plan_id","due_date","action","transaction_id")),
            Map.entry("friends",Set.of("id","name","email","phone","archived","created_at","updated_at")),
            Map.entry("groups",Set.of("id","name","description","archived","created_at","updated_at")),
            Map.entry("groupMembers",Set.of("id","group_id","friend_id","active","joined_at")),
            Map.entry("sharedExpenses",Set.of("id","group_id","title","description","amount","spent_at","paid_by_friend_id",
                    "source_transaction_id","category_id","split_mode","voided","created_at","updated_at")),
            Map.entry("sharedSplits",Set.of("id","shared_expense_id","friend_id","participant_key","amount","created_at")),
            Map.entry("groupSettlements",Set.of("id","group_id","from_friend_id","to_friend_id","amount","note",
                    "settled_at","voided","created_at","linked_transaction_id")),
            Map.entry("upiReviews",Set.of("id","client_event_id","amount","direction","counterparty","occurred_at",
                    "received_at","reference_id","confirmed_reference_id","status","reviewed_at",
                    "linked_transaction_id","source_package","possible_duplicate_of_capture_id")),
            Map.entry("receipts",Set.of("id","transaction_id","shared_expense_id","upi_capture_id","media_type","image")),
            Map.entry("statementPostedRows",Set.of("account_id","row_hash","transaction_id","created_at","match_kind",
                    "unlinked_at","unlink_revision","unlink_request_id","unlink_note")),
            Map.entry("statementRelinks",Set.of("account_id","row_hash","previous_transaction_id","transaction_id",
                    "reviewed_revision","request_id","created_at")));
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final EncryptedBackupService backups;
    private final PrivacyExportService exports;
    public BackupRestoreService(JdbcClient jdbc,JsonMapper json,EncryptedBackupService backups,PrivacyExportService exports){
        this.jdbc=jdbc;this.json=json;this.backups=backups;this.exports=exports;
    }
    public record Preview(String sourceEmail,String exportedAt,Map<String,Integer> counts,boolean restoreAvailable,
                          String message,String restoreToken){}
    public record Result(String status,Map<String,Integer> restored){}
    private record Grant(long user,String session,String backup,Instant expires,boolean consumed){}
    private static ResponseStatusException invalid(String reason){return new ResponseStatusException(HttpStatus.BAD_REQUEST,reason);}
    private static ResponseStatusException conflict(String reason){return new ResponseStatusException(HttpStatus.CONFLICT,reason);}
    private static String hash(String value){
        try{return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private String backupHash(EncryptedBackupService.Envelope envelope){return hash(json.writeValueAsString(envelope));}
    private static long id(JsonNode row,String field){JsonNode value=row.get(field);
        if(value==null || !value.isIntegralNumber() || value.asLong()<=0)throw invalid("Invalid backup ID: "+field);
        return value.asLong();
    }
    private static Long optionalId(JsonNode row,String field){JsonNode value=row.get(field);
        return value==null || value.isNull()?null:id(row,field);
    }
    private static String string(JsonNode row,String field,int max,boolean optional){JsonNode value=row.get(field);
        if(value==null || value.isNull()){
            if(optional)return null;throw invalid("Missing backup field: "+field);
        }
        if(!value.isString() || value.asText().length()>max || (!optional && value.asText().isBlank()))
            throw invalid("Invalid backup field: "+field);
        return value.asText();
    }
    private static boolean bool(JsonNode row,String field){JsonNode value=row.get(field);
        if(value==null || !value.isBoolean())throw invalid("Invalid backup field: "+field);
        return value.asBoolean();
    }
    private static int integer(JsonNode row,String field){JsonNode value=row.get(field);
        if(value==null || !value.isIntegralNumber())throw invalid("Invalid backup field: "+field);
        return value.asInt();
    }
    private static BigDecimal amount(JsonNode row,String field,boolean positive){
        JsonNode value=row.get(field);
        if(value==null || !value.isString())throw invalid("Invalid backup amount: "+field);
        try{BigDecimal number=new BigDecimal(value.asText());
            if(number.scale()>2 || number.scale()<0 || number.precision()-number.scale()>17 ||
                    (positive?number.signum()<=0:number.signum()<0))throw invalid("Invalid backup amount: "+field);
            return number.setScale(2);
        }catch(NumberFormatException bad){throw invalid("Invalid backup amount: "+field);}
    }
    private static BigDecimal signedAmount(JsonNode row,String field){
        JsonNode value=row.get(field);
        if(value==null || !value.isString())throw invalid("Invalid backup amount: "+field);
        try{BigDecimal number=new BigDecimal(value.asText());
            if(number.scale()>2 || number.scale()<0 || number.precision()-number.scale()>17)
                throw invalid("Invalid backup amount: "+field);
            return number.setScale(2);
        }catch(NumberFormatException bad){throw invalid("Invalid backup amount: "+field);}
    }
    private static BigDecimal rate(JsonNode row){return rate(row,"rate");}
    private static BigDecimal rate(JsonNode row,String field){
        String raw=string(row,field,32,false);
        try{BigDecimal value=new BigDecimal(raw);
            if(value.signum()<=0 || value.scale()>12 || value.scale()<0 || value.precision()-value.scale()>12)
                throw invalid("Invalid backup FX rate");
            return value;
        }catch(NumberFormatException bad){throw invalid("Invalid backup FX rate");}
    }
    private static byte[] receiptImage(JsonNode row){
        String encoded=string(row,"image",3_000_000,false);
        try{byte[] image=Base64.getDecoder().decode(encoded);
            if(!string(row,"media_type",16,false).equals(ReceiptService.validateImage(image)))
                throw invalid("Receipt image type differs from its contents");
            return image;
        }catch(IllegalArgumentException bad){throw invalid("Invalid receipt image encoding");}
    }
    private static LocalDateTime time(JsonNode row,String field,boolean optional){
        String value=string(row,field,50,optional);if(value==null)return null;
        try{Instant parsed=Instant.parse(value);int year=parsed.atOffset(ZoneOffset.UTC).getYear();
            if(year<1000 || year>9999)throw invalid("Invalid backup time: "+field);
            return LocalDateTime.ofInstant(parsed,ZoneOffset.UTC);
        }catch(ResponseStatusException bad){throw bad;}
        catch(Exception bad){throw invalid("Invalid backup time: "+field);}
    }
    private static java.sql.Date date(JsonNode row,String field,boolean optional){
        String value=string(row,field,20,optional);if(value==null)return null;
        try{LocalDate parsed=LocalDate.parse(value);if(parsed.getYear()<1000 || parsed.getYear()>9999)
            throw invalid("Invalid backup date: "+field);
            return java.sql.Date.valueOf(parsed);
        }catch(ResponseStatusException bad){throw bad;}
        catch(Exception bad){throw invalid("Invalid backup date: "+field);}
    }
    private static void oneOf(String value,String field,Set<String> allowed){if(!allowed.contains(value))throw invalid("Invalid backup "+field);}
    private static void add(Map<Long,BigDecimal> totals,long account,BigDecimal change){totals.compute(account,(id,old)->old.add(change));}
    private static boolean statementAccountSide(JsonNode entry,long account){
        return entry!=null && ("EXPENSE".equals(entry.path("type").asText()) &&
                Long.valueOf(account).equals(optionalId(entry,"source_account_id")) ||
                "INCOME".equals(entry.path("type").asText()) &&
                Long.valueOf(account).equals(optionalId(entry,"destination_account_id")));
    }

    /** Validate every supported row before the first insert, including the final account balance equation. */
    static void validateRestorable(JsonNode root){
        EncryptedBackupService.validate(root);
        int version=root.path("version").asInt();
        if(version!=4 && version!=5 && version!=6 && version!=7 && version!=8 && version!=9 && version!=10 && version!=11 && version!=12 && version!=13 && version!=14 && version!=15 && version!=16)throw conflict("This older backup has incomplete duplicate or timestamp history; create a fresh backup before restoring");
        if(version>=16 && !root.has("statementRelinks") || version<16 && root.has("statementRelinks"))
            throw conflict("Statement relink history does not match backup version");
        Set<String> rootFields=new HashSet<>(Set.of("format","version","exportedAt","profile"));
        rootFields.addAll(Set.of(SECTIONS));
        if(!rootFields.containsAll(root.propertyNames()))throw conflict("Backup has fields this restore version does not understand");
        for(String section:SECTIONS)if(!SUPPORTED.contains(section) && !root.path(section).isEmpty())
            throw conflict("This backup contains "+section+"; restoring that section is not supported yet");
        JsonNode profile=root.path("profile");String currency=string(profile,"ledger_currency",3,false);
        if(!Set.of("id","email","name","verified_phone","onboarded","ledger_currency","reimbursement_mode","hide_balances")
                .containsAll(profile.propertyNames()))throw conflict("Backup profile has unsupported fields");
        for(var entry:RESTORED_FIELDS.entrySet())for(JsonNode row:root.path(entry.getKey()))
            if(!entry.getValue().containsAll(row.propertyNames()))
                throw conflict("Backup "+entry.getKey()+" has unsupported fields");
        oneOf(currency,"ledger currency",CURRENCIES);
        if(root.path("accounts").isEmpty())throw conflict("This backup has no ledger accounts to restore");
        string(profile,"name",255,false);
        oneOf(string(profile,"reimbursement_mode",16,false),"reimbursement mode",Set.of("CASH_BASED","PERSONAL_SHARE"));
        bool(profile,"hide_balances");
        Map<Long,BigDecimal> totals=new LinkedHashMap<>();Map<Long,String> accountCurrencies=new HashMap<>(),accountTypes=new HashMap<>();
        Map<Long,String> categoryTypes=new HashMap<>();Map<Long,JsonNode> transactions=new HashMap<>();
        for(JsonNode row:root.path("accounts")){
            long account=id(row,"id");
            string(row,"name",255,false);String accountType=string(row,"type",20,false);
            oneOf(accountType,"account type",Set.of("BANK","CASH","CREDIT_CARD","OTHER","WALLET"));
            bool(row,"archived");String accountCurrency=string(row,"currency",3,false);oneOf(accountCurrency,"account currency",CURRENCIES);
            string(row,"provider",120,true);time(row,"created_at",true);
            totals.put(account,amount(row,"opening_balance",false));amount(row,"balance",false);
            accountCurrencies.put(account,accountCurrency);
            accountTypes.put(account,accountType);
        }
        for(JsonNode row:root.path("categories")){
            long category=id(row,"id");string(row,"name",100,false);bool(row,"archived");
            String type=string(row,"type",20,false);oneOf(type,"category type",Set.of("EXPENSE","INCOME","TRANSFER"));
            categoryTypes.put(category,type);
        }
        for(JsonNode row:root.path("transactions")){
            long transaction=id(row,"id");String type=string(row,"type",20,false);
            oneOf(type,"transaction type",Set.of("EXPENSE","INCOME","TRANSFER"));
            BigDecimal value=amount(row,"amount",true);Long source=optionalId(row,"source_account_id");
            Long destination=optionalId(row,"destination_account_id"),category=optionalId(row,"category_id");
            if((type.equals("EXPENSE") && (source==null || destination!=null)) ||
                    (type.equals("INCOME") && (source!=null || destination==null)) ||
                    (type.equals("TRANSFER") && (source==null || destination==null || source.equals(destination) || category!=null)))
                throw invalid("Invalid transaction accounts");
            if(category!=null && !type.equals(categoryTypes.get(category)))throw invalid("Transaction category type differs");
            if(version>=8 && (!row.has("native_amount") || !row.has("native_currency") ||
                    !row.has("ledger_per_native") || !row.has("conversion_date")))
                throw invalid("Missing foreign conversion snapshot fields");
            boolean foreign=row.hasNonNull("native_amount") || row.hasNonNull("native_currency") ||
                    row.hasNonNull("ledger_per_native") || row.hasNonNull("conversion_date");
            BigDecimal accountValue=value;
            if(foreign){
                if(!row.hasNonNull("native_amount") || !row.hasNonNull("native_currency") ||
                        !row.hasNonNull("ledger_per_native") || !row.hasNonNull("conversion_date") || type.equals("TRANSFER"))
                    throw invalid("Incomplete foreign conversion snapshot");
                String nativeCurrency=string(row,"native_currency",3,false);
                Long linkedAccount=source==null?destination:source;
                if(linkedAccount==null || nativeCurrency.equals(currency) ||
                        !nativeCurrency.equals(accountCurrencies.get(linkedAccount)))throw invalid("Foreign entry currency differs");
                accountValue=amount(row,"native_amount",true);
                BigDecimal converted=accountValue.multiply(rate(row,"ledger_per_native"))
                        .setScale(2,java.math.RoundingMode.HALF_UP);
                if(converted.compareTo(value)!=0)throw invalid("Foreign ledger amount differs from conversion snapshot");
                java.sql.Date conversionDate=date(row,"conversion_date",false);
                java.time.LocalDate transactionDay=time(row,"occurred_at",false).toInstant(java.time.ZoneOffset.UTC)
                        .atZone(ValuationRateService.ZONE).toLocalDate();
                if(conversionDate.toLocalDate().isAfter(transactionDay) ||
                        conversionDate.toLocalDate().isBefore(java.time.LocalDate.of(1900,1,1)))
                    throw invalid("Foreign rate date falls outside the transaction period");
            }else{
                if(source!=null && !currency.equals(accountCurrencies.get(source)))throw invalid("Transaction source currency differs");
                if(destination!=null && !currency.equals(accountCurrencies.get(destination)))throw invalid("Transaction destination currency differs");
            }
            string(row,"description",255,true);string(row,"merchant",120,true);string(row,"note",500,true);
            oneOf(string(row,"payment_source",12,false),"transaction payment source",Set.of("MANUAL","UPI"));
            if(foreign && !"MANUAL".equals(row.path("payment_source").asText()))throw invalid("Foreign entry must be manual");
            time(row,"occurred_at",false);time(row,"created_at",false);
            if(!row.path("revision").isIntegralNumber() || row.path("revision").asLong()<0)throw invalid("Invalid transaction revision");
            LocalDateTime deleted=time(row,"deleted_at",true);
            if(deleted==null){if(source!=null)add(totals,source,accountValue.negate());if(destination!=null)add(totals,destination,accountValue);}
            transactions.put(transaction,row);
        }
        Map<Long,BigDecimal> refunded=new HashMap<>(),nativeRefunded=new HashMap<>();
        for(JsonNode row:root.path("refunds")){
            long transaction=id(row,"original_transaction_id"),account=id(row,"account_id");
            JsonNode original=transactions.get(transaction);if(original==null || !"EXPENSE".equals(original.path("type").asText()) ||
                    original.path("deleted_at").isString() || id(original,"source_account_id")!=account)
                throw invalid("Invalid refund original purchase");
            BigDecimal value=amount(row,"amount",true);string(row,"reason",255,true);time(row,"created_at",false);
            if(version>=9 && !row.has("native_amount"))throw invalid("Missing native refund amount field");
            boolean foreign=original.hasNonNull("native_amount"),hasNative=row.hasNonNull("native_amount");
            if(foreign!=hasNative)throw invalid("Invalid native refund snapshot");
            BigDecimal cash=value;
            if(foreign){
                cash=amount(row,"native_amount",true);
                try{
                    BigDecimal expected=ForeignRefundMath.quote(amount(original,"amount",true),
                            amount(original,"native_amount",true),refunded.getOrDefault(transaction,BigDecimal.ZERO),
                            nativeRefunded.getOrDefault(transaction,BigDecimal.ZERO),cash);
                    if(expected.compareTo(value)!=0)throw invalid("Invalid foreign refund reporting value");
                }catch(IllegalArgumentException invalid){throw invalid("Invalid foreign refund amount");}
                nativeRefunded.merge(transaction,cash,BigDecimal::add);
            }
            refunded.merge(transaction,value,BigDecimal::add);add(totals,account,cash);
        }
        for(var entry:refunded.entrySet())if(entry.getValue().compareTo(amount(transactions.get(entry.getKey()),"amount",true))>0)
            throw invalid("Refunds exceed original purchase");
        Set<String> budgetKeys=new HashSet<>();
        for(JsonNode row:root.path("budgets")){
            long category=id(row,"category_id");if(!"EXPENSE".equals(categoryTypes.get(category)))throw invalid("Budget category must be an expense");
            amount(row,"limit_amount",true);amount(row,"planned_amount",false);
            int year=integer(row,"budget_year"),month=integer(row,"budget_month");
            if(year<1900 || year>9999 || month<1 || month>12 || !budgetKeys.add(category+"|"+year+"|"+month))throw invalid("Invalid budget period");
            oneOf(string(row,"rollover_mode",16,false),"rollover mode",Set.of("NONE","POSITIVE_ONLY","FULL"));
            java.sql.Date start=date(row,"period_start",true),end=date(row,"period_end",true);
            if((start==null)!=(end==null) || (start!=null && start.after(end)))throw invalid("Invalid custom budget period");
        }
        for(JsonNode row:root.path("reconciliations")){
            long account=id(row,"account_id");
            BigDecimal before=amount(row,"before_balance",false),after=amount(row,"after_balance",false);
            string(row,"note",255,true);time(row,"created_at",false);
            add(totals,account,after.subtract(before));
        }
        Map<Long,JsonNode> loans=new HashMap<>(),loanEvents=new HashMap<>();
        Set<Long> reversedLoanEvents=new HashSet<>();Map<Long,BigDecimal> repayments=new HashMap<>(),cancelledPrincipals=new HashMap<>();
        Set<Long> opened=new HashSet<>(),cancelledLoans=new HashSet<>();Map<Long,Integer> eventCounts=new HashMap<>();
        Map<Long,BigDecimal> openingPrincipals=new HashMap<>(),principalChanges=new HashMap<>();
        for(JsonNode row:root.path("loans")){
            long loan=id(row,"id"),account=id(row,"opening_account_id");
            String direction=string(row,"direction",8,false);oneOf(direction,"loan direction",Set.of("LENT","BORROWED"));
            string(row,"party",120,false);BigDecimal principal=amount(row,"principal",true);
            BigDecimal outstanding=amount(row,"outstanding",false);
            if(outstanding.compareTo(principal)>0 || !currency.equals(string(row,"currency",3,false)) ||
                    !currency.equals(accountCurrencies.get(account)) || "CREDIT_CARD".equals(accountTypes.get(account)))
                throw invalid("Invalid loan principal, currency or account");
            time(row,"created_at",false);loans.put(loan,row);
        }
        for(JsonNode row:root.path("loanEvents")){
            long loan=id(row,"loan_id"),account=id(row,"account_id");JsonNode parent=loans.get(loan);
            if(parent==null || !currency.equals(accountCurrencies.get(account)) || "CREDIT_CARD".equals(accountTypes.get(account)))
                throw invalid("Invalid loan event account");
            if(cancelledLoans.contains(loan))throw invalid("Cancelled loan has later activity");
            long eventId=id(row,"id");
            String kind=string(row,"kind",8,false);
            oneOf(kind,"loan event kind",version>=15?Set.of("OPEN","REPAY","INTEREST","REVERSAL","ADJUST"):
                    version>=6?Set.of("OPEN","REPAY","INTEREST","REVERSAL"):Set.of("OPEN","REPAY","INTEREST"));
            BigDecimal value=amount(row,"amount",true),delta=signedAmount(row,"account_delta");
            amount(row,"balance_after",false);
            LocalDateTime eventTime=time(row,"created_at",false);
            if(eventTime.isBefore(time(parent,"created_at",false)))throw invalid("Loan event predates its loan");
            if(version>=6 && !row.has("reverses_event_id"))throw invalid("Missing loan reversal reference field");
            JsonNode reversalRef=row.path("reverses_event_id");
            if("REVERSAL".equals(kind)){
                long targetId=id(row,"reverses_event_id");JsonNode target=loanEvents.get(targetId);
                if(target==null || !reversedLoanEvents.add(targetId) ||
                        id(target,"loan_id")!=loan || id(target,"account_id")!=account ||
                        !("REPAY".equals(target.path("kind").asText()) || "INTEREST".equals(target.path("kind").asText()) ||
                                version>=11 && "OPEN".equals(target.path("kind").asText()) &&
                                eventCounts.getOrDefault(loan,0)==1) ||
                        value.compareTo(amount(target,"amount",true))!=0 ||
                        delta.compareTo(signedAmount(target,"account_delta").negate())!=0 ||
                        eventTime.isBefore(time(target,"created_at",false)))
                    throw invalid("Invalid loan reversal target or movement");
                if("REPAY".equals(target.path("kind").asText()))repayments.merge(loan,value.negate(),BigDecimal::add);
                if("OPEN".equals(target.path("kind").asText())){
                    cancelledPrincipals.put(loan,value);cancelledLoans.add(loan);
                }
            }else{
                if(!reversalRef.isMissingNode() && !reversalRef.isNull())throw invalid("Unexpected loan reversal reference");
                String direction=parent.path("direction").asText();
                if("ADJUST".equals(kind)){
                    if(!opened.contains(loan) || account!=id(parent,"opening_account_id") ||
                            delta.abs().compareTo(value)!=0)throw invalid("Invalid loan opening adjustment");
                    principalChanges.merge(loan,"LENT".equals(direction)?delta.negate():delta,BigDecimal::add);
                    if(openingPrincipals.get(loan).add(principalChanges.get(loan)).signum()<=0)
                        throw invalid("Loan adjustment removes the full principal");
                }else{
                    BigDecimal expected=("LENT".equals(direction)=="OPEN".equals(kind))?value.negate():value;
                    if(delta.compareTo(expected)!=0)throw invalid("Loan event account movement differs from recorded amount");
                }
            }
            if("OPEN".equals(kind)){
                if(!opened.add(loan) || version<15 && value.compareTo(amount(parent,"principal",true))!=0 ||
                        account!=id(parent,"opening_account_id"))throw invalid("Loan opening event differs from principal");
                openingPrincipals.put(loan,value);
            }else if("REPAY".equals(kind)){
                if(!opened.contains(loan))throw invalid("Loan repayment predates opening");
                repayments.merge(loan,value,BigDecimal::add);
            }else if(!opened.contains(loan))throw invalid("Loan entry predates opening");
            if(version>=15 && opened.contains(loan) && !cancelledLoans.contains(loan) &&
                    repayments.getOrDefault(loan,BigDecimal.ZERO).compareTo(openingPrincipals.get(loan)
                            .add(principalChanges.getOrDefault(loan,BigDecimal.ZERO)))>0)
                throw invalid("Loan history repays more than its principal at that event");
            loanEvents.put(eventId,row);
            eventCounts.merge(loan,1,Integer::sum);
            add(totals,account,delta);
        }
        for(var entry:loans.entrySet()){
            long loan=entry.getKey();JsonNode row=entry.getValue();
            if(!opened.contains(loan) || version>=15 && openingPrincipals.get(loan)
                    .add(principalChanges.getOrDefault(loan,BigDecimal.ZERO)).compareTo(amount(row,"principal",true))!=0 ||
                    amount(row,"principal",true).subtract(repayments.getOrDefault(loan,BigDecimal.ZERO))
                    .subtract(cancelledPrincipals.getOrDefault(loan,BigDecimal.ZERO))
                    .compareTo(amount(row,"outstanding",false))!=0)throw invalid("Loan outstanding amount differs from events");
        }
        Set<Long> goalAccounts=new HashSet<>();
        for(JsonNode row:root.path("savingsGoals")){
            long account=id(row,"account_id");
            if(!goalAccounts.add(account) || !currency.equals(accountCurrencies.get(account)) ||
                    "CREDIT_CARD".equals(accountTypes.get(account)))throw invalid("Invalid savings goal account");
            string(row,"name",120,false);amount(row,"target_amount",true);bool(row,"archived");time(row,"created_at",false);
        }
        for(JsonNode row:root.path("currencyTransfers")){
            long source=id(row,"source_account_id"),destination=id(row,"destination_account_id");
            String sourceCurrency=string(row,"source_currency",3,false),destinationCurrency=string(row,"destination_currency",3,false);
            if(source==destination || sourceCurrency.equals(destinationCurrency) ||
                    !sourceCurrency.equals(accountCurrencies.get(source)) || !destinationCurrency.equals(accountCurrencies.get(destination)) ||
                    "CREDIT_CARD".equals(accountTypes.get(source)) || "CREDIT_CARD".equals(accountTypes.get(destination)))
                throw invalid("Invalid currency transfer accounts");
            BigDecimal debit=amount(row,"source_amount",true),credit=amount(row,"destination_amount",true);
            BigDecimal fxRate=rate(row),fee=amount(row,"source_fee",false);
            if(debit.multiply(fxRate).setScale(2,RoundingMode.HALF_UP).compareTo(credit)!=0 ||
                    !"MANUAL".equals(string(row,"rate_source",16,false)))throw invalid("Currency transfer rate or source differs");
            time(row,"created_at",false);add(totals,source,debit.add(fee).negate());add(totals,destination,credit);
        }
        for(JsonNode row:root.path("valuationRates")){
            String foreign=string(row,"currency",3,false),quoted=string(row,"ledger_currency",3,false);
            if(!CURRENCIES.contains(foreign) || foreign.equals(currency) || !currency.equals(quoted))
                throw invalid("Invalid valuation currency pair");
            rate(row,"ledger_per_unit");
            LocalDate rateDate=date(row,"rate_date",false).toLocalDate();
            if(rateDate.isAfter(LocalDate.now(ValuationRateService.ZONE)))throw invalid("Future valuation rate date");
            time(row,"created_at",false);
        }
        Map<Long,JsonNode> plans=new HashMap<>();
        for(JsonNode row:root.path("recurringPlans")){
            long plan=id(row,"id");String type=string(row,"type",8,false);
            oneOf(type,"recurring type",Set.of("EXPENSE","INCOME","TRANSFER"));
            Long source=optionalId(row,"source_id"),destination=optionalId(row,"destination_id"),category=optionalId(row,"category_id");
            if((type.equals("EXPENSE") && (source==null || destination!=null)) ||
                    (type.equals("INCOME") && (source!=null || destination==null)) ||
                    (type.equals("TRANSFER") && (source==null || destination==null || source.equals(destination) || category!=null)) ||
                    (category!=null && !type.equals(categoryTypes.get(category))))throw invalid("Invalid recurring plan links");
            if(source!=null && !currency.equals(accountCurrencies.get(source)) ||
                    destination!=null && !currency.equals(accountCurrencies.get(destination)))throw invalid("Recurring plan currency differs");
            string(row,"title",100,false);amount(row,"amount",true);
            java.sql.Date first=date(row,"first_date",false),next=date(row,"next_date",false);
            if(first.after(next) || first.toLocalDate().getYear()<2000 || first.toLocalDate().getYear()>2100)
                throw invalid("Invalid recurring plan dates");
            oneOf(string(row,"frequency",8,false),"recurring frequency",Set.of("DAILY","WEEKLY","MONTHLY","YEARLY"));
            int days=integer(row,"reminder_days");if(days<0 || days>7)throw invalid("Invalid recurring reminder days");
            bool(row,"auto_post");bool(row,"paused");string(row,"last_error",255,true);plans.put(plan,row);
        }
        Set<Long> replaced=new HashSet<>();
        for(JsonNode row:root.path("recurringPlans")){
            Long predecessor=optionalId(row,"replaces_plan_id");
            if(predecessor==null)continue;
            long id=id(row,"id");JsonNode old=plans.get(predecessor);
            boolean oldHasHistory=false;
            for(JsonNode occurrence:root.path("recurringOccurrences"))
                if(occurrence.path("plan_id").asLong()==predecessor){oldHasHistory=true;break;}
            if(version<12 || old==null || predecessor==id || !replaced.add(predecessor) ||
                    !bool(old,"paused") || !oldHasHistory ||
                    date(row,"first_date",false).before(date(old,"next_date",false)))
                throw invalid("Invalid recurring successor link");
            Set<Long> seen=new HashSet<>(Set.of(id));Long cursor=predecessor;
            while(cursor!=null){if(!seen.add(cursor))throw invalid("Cyclic recurring successor link");
                cursor=optionalId(plans.get(cursor),"replaces_plan_id");}
        }
        Map<Long,LocalDate> nextDue=new HashMap<>();Set<Long> recordedTransactions=new HashSet<>();
        for(var entry:plans.entrySet())nextDue.put(entry.getKey(),date(entry.getValue(),"first_date",false).toLocalDate());
        for(JsonNode row:root.path("recurringOccurrences")){
            long planId=id(row,"plan_id");JsonNode plan=plans.get(planId);
            java.sql.Date due=date(row,"due_date",false);
            if(plan==null || !due.toLocalDate().equals(nextDue.get(planId)) || !due.before(date(plan,"next_date",false)))
                throw invalid("Invalid recurring occurrence date");
            nextDue.put(planId,RecurringService.nextDate(date(plan,"first_date",false).toLocalDate(),
                    due.toLocalDate(),string(plan,"frequency",8,false)));
            String action=string(row,"action",6,false);oneOf(action,"recurring action",Set.of("RECORD","SKIP"));
            Long transaction=optionalId(row,"transaction_id");
            if(action.equals("SKIP") && transaction!=null || action.equals("RECORD") && transaction==null)
                throw invalid("Recurring occurrence action differs from transaction");
            if(transaction!=null){JsonNode entry=transactions.get(transaction);
                if(entry==null || !recordedTransactions.add(transaction) ||
                        time(entry,"deleted_at",true)!=null ||
                        !time(entry,"occurred_at",false).toInstant(ZoneOffset.UTC).atZone(RecurringService.ZONE).toLocalDate().equals(due.toLocalDate()) ||
                        !"MANUAL".equals(entry.path("payment_source").asText()) ||
                        !plan.path("type").asText().equals(entry.path("type").asText()) ||
                        amount(plan,"amount",true).compareTo(amount(entry,"amount",true))!=0 ||
                        !java.util.Objects.equals(optionalId(plan,"source_id"),optionalId(entry,"source_account_id")) ||
                        !java.util.Objects.equals(optionalId(plan,"destination_id"),optionalId(entry,"destination_account_id")) ||
                        !java.util.Objects.equals(optionalId(plan,"category_id"),optionalId(entry,"category_id")))
                    throw invalid("Recurring occurrence transaction differs from plan");
            }
        }
        for(var entry:plans.entrySet())if(!nextDue.get(entry.getKey()).equals(date(entry.getValue(),"next_date",false).toLocalDate()))
            throw invalid("Recurring next date differs from occurrence history");
        Map<Long,JsonNode> friends=new HashMap<>(),groups=new HashMap<>(),shared=new HashMap<>();
        for(JsonNode row:root.path("friends")){
            long friend=id(row,"id");string(row,"name",120,false);string(row,"email",254,true);
            string(row,"phone",20,true);bool(row,"archived");time(row,"created_at",false);time(row,"updated_at",false);
            friends.put(friend,row);
        }
        for(JsonNode row:root.path("groups")){
            long group=id(row,"id");string(row,"name",120,false);string(row,"description",500,true);
            bool(row,"archived");time(row,"created_at",false);time(row,"updated_at",false);groups.put(group,row);
        }
        Set<String> memberships=new HashSet<>();
        for(JsonNode row:root.path("groupMembers")){
            long group=id(row,"group_id"),friend=id(row,"friend_id");
            if(!groups.containsKey(group) || !friends.containsKey(friend) || !memberships.add(group+"|"+friend))
                throw invalid("Invalid group membership");
            bool(row,"active");time(row,"joined_at",false);
        }
        Set<Long> linkedExpenses=new HashSet<>();Map<Long,List<JsonNode>> splitsByExpense=new HashMap<>();
        Map<Long,Map<String,BigDecimal>> groupNets=new HashMap<>();
        for(JsonNode row:root.path("sharedExpenses")){
            long expense=id(row,"id"),group=id(row,"group_id");
            Long payer=optionalId(row,"paid_by_friend_id"),source=optionalId(row,"source_transaction_id"),
                    category=optionalId(row,"category_id");
            if(!groups.containsKey(group) || payer!=null && !memberships.contains(group+"|"+payer) ||
                    category!=null && !"EXPENSE".equals(categoryTypes.get(category)))throw invalid("Invalid shared expense links");
            BigDecimal value=amount(row,"amount",true);
            if(source!=null){JsonNode entry=transactions.get(source);
                if(payer!=null || !linkedExpenses.add(source) || entry==null ||
                        !"EXPENSE".equals(entry.path("type").asText()) || time(entry,"deleted_at",true)!=null ||
                        entry.hasNonNull("native_amount") ||
                        amount(entry,"amount",true).compareTo(value)!=0)throw invalid("Invalid linked shared purchase");
            }
            string(row,"title",120,false);string(row,"description",500,true);
            String mode=string(row,"split_mode",12,true);
            if(mode!=null)oneOf(mode,"shared split mode",Set.of("EQUAL","EXACT","PERCENTAGE","CUSTOM"));
            bool(row,"voided");time(row,"spent_at",false);time(row,"created_at",false);time(row,"updated_at",false);
            shared.put(expense,row);splitsByExpense.put(expense,new ArrayList<>());
        }
        for(JsonNode row:root.path("sharedSplits")){
            long expense=id(row,"shared_expense_id");JsonNode parent=shared.get(expense);
            if(parent==null)throw invalid("Invalid shared split expense");
            Long friend=optionalId(row,"friend_id");long group=id(parent,"group_id");
            if(friend!=null && !memberships.contains(group+"|"+friend))throw invalid("Split friend is not a group member");
            String key=friend==null?"OWNER":"FRIEND:"+friend;
            if(!key.equals(string(row,"participant_key",64,false)))throw invalid("Split participant key differs from friend");
            amount(row,"amount",true);time(row,"created_at",false);splitsByExpense.get(expense).add(row);
        }
        for(var entry:shared.entrySet()){
            long expense=entry.getKey();JsonNode row=entry.getValue();List<JsonNode> splits=splitsByExpense.get(expense);
            if(splits.isEmpty() || splits.size()>100)throw invalid("Shared expense has no valid splits");
            BigDecimal total=BigDecimal.ZERO;Set<String> participants=new HashSet<>();
            for(JsonNode split:splits){
                String key=string(split,"participant_key",64,false);
                if(!participants.add(key))throw invalid("Duplicate shared participant");
                total=total.add(amount(split,"amount",true));
            }
            if(total.compareTo(amount(row,"amount",true))!=0)throw invalid("Shared splits do not equal expense");
            if(!bool(row,"voided")){
                long group=id(row,"group_id");Map<String,BigDecimal> net=groupNets.computeIfAbsent(group,k->new HashMap<>());
                Long payer=optionalId(row,"paid_by_friend_id");
                net.merge(payer==null?"OWNER":"FRIEND:"+payer,total,BigDecimal::add);
                for(JsonNode split:splits)net.merge(string(split,"participant_key",64,false),
                        amount(split,"amount",true).negate(),BigDecimal::add);
            }
        }
        Map<Long,BigDecimal> matchedCashTransactions=new HashMap<>();
        Map<Long,String> matchedCashDirections=new HashMap<>();
        for(JsonNode row:root.path("groupSettlements")){
            long group=id(row,"group_id");Long from=optionalId(row,"from_friend_id"),to=optionalId(row,"to_friend_id");
            if(!groups.containsKey(group) || java.util.Objects.equals(from,to) ||
                    from!=null && !memberships.contains(group+"|"+from) ||
                    to!=null && !memberships.contains(group+"|"+to))throw invalid("Invalid settlement participants");
            BigDecimal value=amount(row,"amount",true);string(row,"note",255,true);
            if(version>=5 && !row.has("linked_transaction_id"))throw invalid("Missing settlement cash match field");
            Long linked=optionalId(row,"linked_transaction_id");
            if(linked!=null){
                JsonNode entry=transactions.get(linked);
                String required=to==null?"INCOME":from==null?"EXPENSE":null;
                boolean upi=entry!=null && "UPI".equals(entry.path("payment_source").asText());
                long matchingReviews=upi?java.util.stream.StreamSupport.stream(root.path("upiReviews").spliterator(),false)
                        .filter(review->linked.equals(optionalId(review,"linked_transaction_id")) &&
                                "CONFIRMED".equals(review.path("status").asText())).count():0;
                if(required==null || entry==null || version<10 && matchedCashTransactions.containsKey(linked) ||
                        !required.equals(entry.path("type").asText()) ||
                        !("MANUAL".equals(entry.path("payment_source").asText()) || upi) ||
                        upi && (matchingReviews!=1 || matchedCashTransactions.containsKey(linked) ||
                                value.compareTo(amount(entry,"amount",true))!=0) ||
                        optionalId(entry,"category_id")!=null || time(entry,"deleted_at",true)!=null ||
                        (version<10 ? value.compareTo(amount(entry,"amount",true))!=0 :
                                matchedCashTransactions.getOrDefault(linked,BigDecimal.ZERO).add(value)
                                        .compareTo(amount(entry,"amount",true))>0) ||
                        matchedCashDirections.containsKey(linked) && !required.equals(matchedCashDirections.get(linked)) ||
                        recordedTransactions.contains(linked) || linkedExpenses.contains(linked) ||
                        !currency.equals(accountCurrencies.get(optionalId(entry,
                                required.equals("INCOME")?"destination_account_id":"source_account_id"))) ||
                        java.util.stream.StreamSupport.stream(root.path("refunds").spliterator(),false)
                                .anyMatch(refund->linked.equals(optionalId(refund,"original_transaction_id"))))
                    throw invalid("Invalid settlement cash match");
                matchedCashTransactions.merge(linked,value,BigDecimal::add);
                matchedCashDirections.put(linked,required);
            }
            bool(row,"voided");time(row,"settled_at",false);time(row,"created_at",false);
            if(linked!=null && bool(row,"voided"))throw invalid("Voided settlement has a cash match");
            if(!bool(row,"voided")){
                Map<String,BigDecimal> net=groupNets.computeIfAbsent(group,k->new HashMap<>());
                String sender=from==null?"OWNER":"FRIEND:"+from,receiver=to==null?"OWNER":"FRIEND:"+to;
                BigDecimal debt=net.getOrDefault(sender,BigDecimal.ZERO),credit=net.getOrDefault(receiver,BigDecimal.ZERO);
                if(debt.signum()>=0 || credit.signum()<=0 || value.compareTo(debt.negate().min(credit))>0)
                    throw invalid("Settlement exceeds shared balance");
                net.put(sender,debt.add(value));net.put(receiver,credit.subtract(value));
            }
        }
        Map<Long,JsonNode> captures=new HashMap<>();Set<String> eventIds=new HashSet<>(),confirmedReferences=new HashSet<>();
        Set<Long> linkedUpiTransactions=new HashSet<>();
        for(JsonNode row:root.path("upiReviews")){
            long capture=id(row,"id");String event=string(row,"client_event_id",36,false);
            try{if(!UUID.fromString(event).toString().equals(event))throw new IllegalArgumentException();}
            catch(IllegalArgumentException bad){throw invalid("Invalid UPI event ID");}
            if(!eventIds.add(event))throw invalid("Duplicate UPI event ID");
            amount(row,"amount",true);String direction=string(row,"direction",8,false);
            oneOf(direction,"UPI direction",Set.of("DEBIT","CREDIT","UNKNOWN"));
            string(row,"counterparty",120,true);
            if(!string(row,"source_package",180,false).matches("[A-Za-z0-9_.]+"))
                throw invalid("Invalid UPI source package");
            String reference=string(row,"reference_id",80,true),confirmedReference=string(row,"confirmed_reference_id",80,true);
            if(reference!=null && !reference.equals(reference.toUpperCase(java.util.Locale.ROOT)))
                throw invalid("Invalid UPI reference");
            time(row,"occurred_at",false);time(row,"received_at",false);
            String status=string(row,"status",20,false);
            oneOf(status,"UPI review status",Set.of("CONFIRMED","DISMISSED","PENDING_REVIEW","POSSIBLE_DUPLICATE"));
            LocalDateTime reviewed=time(row,"reviewed_at",true);Long linked=optionalId(row,"linked_transaction_id");
            if((status.equals("CONFIRMED") != (linked!=null && reviewed!=null)) ||
                    !java.util.Objects.equals(status.equals("CONFIRMED")?reference:null,confirmedReference))
                throw invalid("UPI status differs from its review and reference");
            if(status.equals("DISMISSED") && reviewed==null ||
                    (status.equals("PENDING_REVIEW") || status.equals("POSSIBLE_DUPLICATE")) && reviewed!=null)
                throw invalid("UPI review timestamp differs from status");
            if(status.equals("CONFIRMED")){
                JsonNode entry=transactions.get(linked);
                if(entry==null || !"UPI".equals(entry.path("payment_source").asText()) ||
                        !Set.of("EXPENSE","INCOME").contains(entry.path("type").asText()) ||
                        time(entry,"deleted_at",true)!=null || !linkedUpiTransactions.add(linked) ||
                        reference!=null && !confirmedReferences.add(reference))
                    throw invalid("Invalid confirmed UPI transaction or duplicate reference");
            }
            Long duplicate=optionalId(row,"possible_duplicate_of_capture_id");
            if(duplicate!=null && duplicate==capture)throw invalid("UPI capture duplicates itself");
            captures.put(capture,row);
        }
        for(JsonNode row:root.path("upiReviews")){
            Long duplicate=optionalId(row,"possible_duplicate_of_capture_id");
            if(duplicate!=null && !captures.containsKey(duplicate))throw invalid("UPI duplicate target is missing");
        }
        for(JsonNode row:root.path("transactions"))if("UPI".equals(row.path("payment_source").asText()) &&
                !linkedUpiTransactions.contains(id(row,"id")))throw invalid("UPI transaction has no confirmed capture");
        Set<String> receiptTargets=new HashSet<>();
        for(JsonNode row:root.path("receipts")){
            Long transaction=optionalId(row,"transaction_id"),expense=optionalId(row,"shared_expense_id"),
                    capture=optionalId(row,"upi_capture_id");
            String target=transaction!=null?"T"+transaction:expense!=null?"S"+expense:"U"+capture;
            if(!receiptTargets.add(target))throw invalid("Duplicate receipt target");
            receiptImage(row);
        }
        Map<String,JsonNode> statementRelinks=new HashMap<>();Set<String> relinkRequests=new HashSet<>();
        for(JsonNode relink:root.path("statementRelinks")){
            long account=id(relink,"account_id"),previous=id(relink,"previous_transaction_id"),
                    current=id(relink,"transaction_id");
            String key=account+"|"+string(relink,"row_hash",64,false);
            String request=string(relink,"request_id",36,false);
            try{if(!UUID.fromString(request).toString().equals(request))throw new IllegalArgumentException();}
            catch(Exception bad){throw invalid("Invalid statement relink request ID");}
            JsonNode before=transactions.get(previous),after=transactions.get(current);
            JsonNode revision=relink.path("reviewed_revision");
            if(before==null || after==null || !revision.isIntegralNumber() || revision.asLong()<0 ||
                    revision.asLong()>after.path("revision").asLong() ||
                    !relinkRequests.add(request) || statementRelinks.putIfAbsent(key,relink)!=null ||
                    !string(relink,"row_hash",64,false).matches("[0-9a-f]{64}") ||
                    time(relink,"created_at",false).isBefore(time(before,"created_at",false)))
                throw invalid("Invalid statement relink history");
        }
        Set<Long> claimedStatementTransactions=new HashSet<>();
        for(JsonNode row:root.path("statementPostedRows")){
            long account=id(row,"account_id"),transaction=id(row,"transaction_id");
            JsonNode entry=transactions.get(transaction);String fingerprint=string(row,"row_hash",64,false);
            JsonNode relink=statementRelinks.remove(account+"|"+fingerprint);
            if(version>=13 && !row.has("match_kind"))throw invalid("Missing statement match kind");
            if(version<13 && row.has("match_kind"))throw invalid("Statement match kind needs a newer backup version");
            for(String field:List.of("unlinked_at","unlink_revision","unlink_request_id","unlink_note"))
                if(version>=14 && !row.has(field) || version<14 && row.has(field))
                    throw invalid("Statement unlink history does not match backup version");
            String kind=version>=13?string(row,"match_kind",8,false):"POSTED";
            oneOf(kind,"statement match kind",version>=14?Set.of("POSTED","MATCHED","UNLINKED"):
                    Set.of("POSTED","MATCHED"));
            LocalDateTime unlinkedAt=version>=14?time(row,"unlinked_at",true):null;
            JsonNode unlinkRevisionNode=row.path("unlink_revision");
            Long unlinkRevision=version>=14 && unlinkRevisionNode.isIntegralNumber() &&
                    unlinkRevisionNode.asLong()>=0?unlinkRevisionNode.asLong():null;
            String unlinkRequest=version>=14?string(row,"unlink_request_id",36,true):null;
            String unlinkNote=version>=14?string(row,"unlink_note",255,true):null;
            if("UNLINKED".equals(kind)){
                if(unlinkedAt==null || unlinkRevision==null || unlinkNote==null || unlinkNote.isBlank())
                    throw invalid("Incomplete statement unlink history");
                try{if(!UUID.fromString(unlinkRequest).toString().equals(unlinkRequest))throw new IllegalArgumentException();}
                catch(Exception bad){throw invalid("Invalid statement unlink request ID");}
            }else if(relink==null && (row.hasNonNull("unlinked_at") || row.hasNonNull("unlink_revision") ||
                    row.hasNonNull("unlink_request_id") || row.hasNonNull("unlink_note")))
                throw invalid("Active statement row has unlink history");
            if(relink!=null){
                long previous=id(relink,"previous_transaction_id");
                JsonNode prior=transactions.get(previous);
                if(!"MATCHED".equals(kind) || unlinkedAt==null || unlinkRevision==null ||
                        unlinkRequest==null || unlinkNote==null || unlinkNote.isBlank() ||
                        id(relink,"transaction_id")!=transaction ||
                        time(relink,"created_at",false).isBefore(unlinkedAt) ||
                        prior==null || !statementAccountSide(prior,account) ||
                        !statementAccountSide(entry,account) ||
                        previous!=transaction && !claimedStatementTransactions.add(previous))
                    throw invalid("Statement relink does not match its prior unlink and current target");
            }
            if(!fingerprint.matches("[0-9a-f]{64}") || entry==null ||
                    !claimedStatementTransactions.add(transaction) ||
                    "MATCHED".equals(kind) && time(entry,"deleted_at",true)!=null ||
                    !("EXPENSE".equals(entry.path("type").asText()) && optionalId(entry,"source_account_id")!=null &&
                            optionalId(entry,"source_account_id")==account ||
                      "INCOME".equals(entry.path("type").asText()) && optionalId(entry,"destination_account_id")!=null &&
                            optionalId(entry,"destination_account_id")==account) ||
                    !currency.equals(accountCurrencies.get(account)))throw invalid("Invalid posted statement row link");
            LocalDateTime createdAt=time(row,"created_at",false);
            if(unlinkedAt!=null && unlinkedAt.isBefore(createdAt))
                throw invalid("Statement unlink predates its match");
        }
        if(!statementRelinks.isEmpty())throw invalid("Statement relink has no owned row");
        for(JsonNode row:root.path("accounts"))if(totals.get(id(row,"id")).compareTo(amount(row,"balance",false))!=0)
            throw invalid("Account balance does not match opening balance and ledger movements");
    }

    private boolean targetEmpty(long user){
        Map<String,Object> current=exports.export(user);
        for(String section:SECTIONS)if(!((java.util.List<?>)current.get(section)).isEmpty())return false;
        return true;
    }
    @Transactional
    public Preview preview(long user,UUID session,String passphrase,EncryptedBackupService.Envelope envelope){
        JsonNode snapshot=backups.openSnapshot(user,passphrase,envelope);
        Map<String,Integer> counts=EncryptedBackupService.validate(snapshot);
        String reason=null;
        try{validateRestorable(snapshot);}catch(ResponseStatusException unsupported){reason=unsupported.getReason();}
        if(reason==null && !targetEmpty(user))reason="Restore requires an empty ledger; existing data is protected";
        String token=null;
        if(reason==null){
            token=UUID.randomUUID().toString()+UUID.randomUUID();
            jdbc.sql("INSERT INTO backup_restore_grants(user_id,session_id,token_hash,backup_hash,expires_at) VALUES(:user,:session,:token,:backup,:expires)")
                    .param("user",user).param("session",session.toString()).param("token",hash(token))
                    .param("backup",backupHash(envelope)).param("expires",Timestamp.from(Instant.now().plusSeconds(600))).update();
        }
        return new Preview(snapshot.path("profile").path("email").asText(),snapshot.path("exportedAt").asText(),
                counts,reason==null,reason==null?"Ready for explicit restore into this empty ledger. No financial data changed.":reason,token);
    }
    @Transactional
    public Result restore(long user,UUID session,String passphrase,EncryptedBackupService.Envelope envelope,
                          String token,String confirmation){
        if(!"RESTORE MY EMPTY LEDGER".equals(confirmation))throw invalid("Type the restore confirmation exactly");
        if(token==null || token.length()>100)throw invalid("Missing restore preview token");
        jdbc.sql("SELECT id FROM users WHERE id=:user FOR UPDATE").param("user",user).query(Long.class)
                .optional().orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        Grant grant=jdbc.sql("SELECT user_id,session_id,backup_hash,expires_at,consumed_at FROM backup_restore_grants WHERE token_hash=:token FOR UPDATE")
                .param("token",hash(token)).query((rs,n)->new Grant(rs.getLong(1),rs.getString(2),rs.getString(3),
                        rs.getTimestamp(4).toInstant(),rs.getTimestamp(5)!=null))
                .optional().orElseThrow(()->conflict("Restore preview expired or missing"));
        if(grant.user()!=user || !session.toString().equals(grant.session()) ||
                !backupHash(envelope).equals(grant.backup()))throw conflict("Restore preview does not match this session and backup");
        if(grant.consumed())return new Result("ALREADY_RESTORED",Map.of());
        if(grant.expires().isBefore(Instant.now()))throw conflict("Restore preview expired");
        JsonNode snapshot=backups.openSnapshot(user,passphrase,envelope);
        validateRestorable(snapshot);
        if(!targetEmpty(user))throw conflict("Ledger is no longer empty; run preview again after resolving existing data");
        String currency=string(snapshot.path("profile"),"ledger_currency",3,false);
        JsonNode profile=snapshot.path("profile");
        jdbc.sql("UPDATE users SET name=:name,ledger_currency=:currency,reimbursement_mode=:mode,hide_balances=:hidden,onboarded=1 WHERE id=:user")
                .param("name",string(profile,"name",255,false)).param("currency",currency)
                .param("mode",string(profile,"reimbursement_mode",16,false))
                .param("hidden",bool(profile,"hide_balances")).param("user",user).update();
        Map<Long,Long> accounts=new HashMap<>(),categories=new HashMap<>(),transactions=new HashMap<>();
        for(JsonNode row:snapshot.path("accounts")){
            jdbc.sql("INSERT INTO accounts(user_id,name,type,archived,balance,opening_balance,currency,provider,created_at) VALUES(:user,:name,:type,:archived,:balance,:opening,:currency,:provider,:created)")
                    .param("user",user).param("name",string(row,"name",255,false)).param("type",string(row,"type",20,false))
                    .param("archived",bool(row,"archived")).param("balance",amount(row,"balance",false))
                    .param("opening",amount(row,"opening_balance",false)).param("currency",string(row,"currency",3,false))
                    .param("provider",string(row,"provider",120,true)).param("created",time(row,"created_at",true)).update();
            accounts.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("categories")){
            jdbc.sql("INSERT INTO categories(user_id,name,type,archived) VALUES(:user,:name,:type,:archived)")
                    .param("user",user).param("name",string(row,"name",100,false))
                    .param("type",string(row,"type",20,false)).param("archived",bool(row,"archived")).update();
            categories.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("transactions")){
            jdbc.sql("INSERT INTO transactions(user_id,type,amount,native_amount,native_currency,ledger_per_native,conversion_date,category_id,source_account_id,destination_account_id,description,merchant,note,payment_source,occurred_at,created_at,revision,deleted_at) "+
                    "VALUES(:user,:type,:amount,:nativeAmount,:nativeCurrency,:rate,:conversionDate,:category,:source,:destination,:description,:merchant,:note,:payment,:occurred,:created,:revision,:deleted)")
                    .param("user",user).param("type",string(row,"type",20,false)).param("amount",amount(row,"amount",true))
                    .param("nativeAmount",row.hasNonNull("native_amount")?amount(row,"native_amount",true):null)
                    .param("nativeCurrency",string(row,"native_currency",3,true))
                    .param("rate",row.hasNonNull("ledger_per_native")?rate(row,"ledger_per_native"):null)
                    .param("conversionDate",date(row,"conversion_date",true))
                    .param("category",mapped(categories,optionalId(row,"category_id")))
                    .param("source",mapped(accounts,optionalId(row,"source_account_id")))
                    .param("destination",mapped(accounts,optionalId(row,"destination_account_id")))
                    .param("description",string(row,"description",255,true)).param("merchant",string(row,"merchant",120,true))
                    .param("note",string(row,"note",500,true))
                    .param("payment",string(row,"payment_source",12,false))
                    .param("occurred",time(row,"occurred_at",false)).param("created",time(row,"created_at",false))
                    .param("revision",row.path("revision").asLong()).param("deleted",time(row,"deleted_at",true)).update();
            transactions.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("refunds"))jdbc.sql("INSERT INTO refunds(user_id,original_transaction_id,account_id,amount,native_amount,reason,created_at) VALUES(:user,:transaction,:account,:amount,:nativeAmount,:reason,:created)")
                .param("user",user).param("transaction",mapped(transactions,id(row,"original_transaction_id")))
                .param("account",mapped(accounts,id(row,"account_id"))).param("amount",amount(row,"amount",true))
                .param("nativeAmount",row.hasNonNull("native_amount")?amount(row,"native_amount",true):null)
                .param("reason",string(row,"reason",255,true)).param("created",time(row,"created_at",false)).update();
        for(JsonNode row:snapshot.path("budgets"))jdbc.sql("INSERT INTO budgets(user_id,category_id,limit_amount,budget_year,budget_month,rollover_mode,period_start,period_end,planned_amount) "+
                "VALUES(:user,:category,:limit,:year,:month,:rollover,:start,:end,:planned)")
                .param("user",user).param("category",mapped(categories,id(row,"category_id")))
                .param("limit",amount(row,"limit_amount",true)).param("year",integer(row,"budget_year"))
                .param("month",integer(row,"budget_month")).param("rollover",string(row,"rollover_mode",16,false))
                .param("start",date(row,"period_start",true)).param("end",date(row,"period_end",true))
                .param("planned",amount(row,"planned_amount",false)).update();
        for(JsonNode row:snapshot.path("reconciliations"))jdbc.sql("INSERT INTO account_reconciliations(account_id,request_id,before_balance,after_balance,note,created_at) "+
                "VALUES(:account,:key,:before,:after,:note,:created)")
                .param("account",mapped(accounts,id(row,"account_id")))
                .param("key",UUID.nameUUIDFromBytes(("restore-reconciliation|"+user+"|"+id(row,"id")).getBytes(StandardCharsets.UTF_8)).toString())
                .param("before",amount(row,"before_balance",false)).param("after",amount(row,"after_balance",false))
                .param("note",string(row,"note",255,true)).param("created",time(row,"created_at",false)).update();
        Map<Long,Long> loans=new HashMap<>();
        for(JsonNode row:snapshot.path("loans")){
            jdbc.sql("INSERT INTO loans(user_id,opening_account_id,direction,party,principal,outstanding,currency,created_at) "+
                    "VALUES(:user,:account,:direction,:party,:principal,:outstanding,:currency,:created)")
                    .param("user",user).param("account",mapped(accounts,id(row,"opening_account_id")))
                    .param("direction",string(row,"direction",8,false)).param("party",string(row,"party",120,false))
                    .param("principal",amount(row,"principal",true)).param("outstanding",amount(row,"outstanding",false))
                    .param("currency",string(row,"currency",3,false)).param("created",time(row,"created_at",false)).update();
            loans.put(id(row,"id"),lastId());
        }
        Map<Long,Long> restoredLoanEvents=new HashMap<>();
        for(JsonNode row:snapshot.path("loanEvents")){
            JsonNode reverse=row.path("reverses_event_id");
            jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,reverses_event_id,created_at) "+
                "VALUES(:loan,:user,:account,:key,:fingerprint,:kind,:amount,:delta,:balance,:reverse,:created)")
                .param("loan",mapped(loans,id(row,"loan_id"))).param("user",user)
                .param("account",mapped(accounts,id(row,"account_id")))
                .param("key",UUID.nameUUIDFromBytes(("restore-loan-event|"+user+"|"+id(row,"id")).getBytes(StandardCharsets.UTF_8)).toString())
                .param("fingerprint",hash(json.writeValueAsString(row)))
                .param("kind",string(row,"kind",8,false)).param("amount",amount(row,"amount",true))
                .param("delta",signedAmount(row,"account_delta")).param("balance",amount(row,"balance_after",false))
                .param("reverse",reverse.isMissingNode() || reverse.isNull()?null:mapped(restoredLoanEvents,id(row,"reverses_event_id")))
                .param("created",time(row,"created_at",false)).update();
            restoredLoanEvents.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("savingsGoals"))jdbc.sql("INSERT INTO savings_goals(user_id,account_id,name,target_amount,archived,created_at) "+
                "VALUES(:user,:account,:name,:target,:archived,:created)")
                .param("user",user).param("account",mapped(accounts,id(row,"account_id")))
                .param("name",string(row,"name",120,false)).param("target",amount(row,"target_amount",true))
                .param("archived",bool(row,"archived")).param("created",time(row,"created_at",false)).update();
        for(JsonNode row:snapshot.path("currencyTransfers"))jdbc.sql("INSERT INTO fx_transfers(user_id,source_account_id,destination_account_id,request_id,fingerprint,source_currency,destination_currency,source_amount,destination_amount,rate,source_fee,rate_source,created_at) "+
                "VALUES(:user,:source,:destination,:key,:fingerprint,:sourceCurrency,:destinationCurrency,:debit,:credit,:rate,:fee,:rateSource,:created)")
                .param("user",user).param("source",mapped(accounts,id(row,"source_account_id")))
                .param("destination",mapped(accounts,id(row,"destination_account_id")))
                .param("key",UUID.nameUUIDFromBytes(("restore-fx|"+user+"|"+id(row,"id")).getBytes(StandardCharsets.UTF_8)).toString())
                .param("fingerprint",hash(json.writeValueAsString(row)))
                .param("sourceCurrency",string(row,"source_currency",3,false))
                .param("destinationCurrency",string(row,"destination_currency",3,false))
                .param("debit",amount(row,"source_amount",true)).param("credit",amount(row,"destination_amount",true))
                .param("rate",rate(row)).param("fee",amount(row,"source_fee",false))
                .param("rateSource",string(row,"rate_source",16,false)).param("created",time(row,"created_at",false)).update();
        for(JsonNode row:snapshot.path("valuationRates"))jdbc.sql("INSERT INTO fx_valuation_rates(user_id,currency,ledger_currency,ledger_per_unit,rate_date,request_id,fingerprint,created_at) "+
                "VALUES(:user,:currency,:ledger,:rate,:date,:key,:fingerprint,:created)")
                .param("user",user).param("currency",string(row,"currency",3,false))
                .param("ledger",string(row,"ledger_currency",3,false)).param("rate",rate(row,"ledger_per_unit"))
                .param("date",date(row,"rate_date",false))
                .param("key",UUID.nameUUIDFromBytes(("restore-valuation|"+user+"|"+id(row,"id")).getBytes(StandardCharsets.UTF_8)).toString())
                .param("fingerprint",hash(json.writeValueAsString(row))).param("created",time(row,"created_at",false)).update();
        Map<Long,Long> plans=new HashMap<>();
        for(JsonNode row:snapshot.path("recurringPlans")){
            jdbc.sql("INSERT INTO recurring_plans(user_id,client_id,fingerprint,title,type,amount,source_id,destination_id,category_id,first_date,next_date,frequency,reminder_days,auto_post,paused,last_error) "+
                    "VALUES(:user,:key,:fingerprint,:title,:type,:amount,:source,:destination,:category,:first,:next,:frequency,:days,:auto,:paused,:error)")
                    .param("user",user)
                    .param("key",UUID.nameUUIDFromBytes(("restore-recurring|"+user+"|"+id(row,"id")).getBytes(StandardCharsets.UTF_8)).toString())
                    .param("fingerprint",hash(json.writeValueAsString(row))).param("title",string(row,"title",100,false))
                    .param("type",string(row,"type",8,false)).param("amount",amount(row,"amount",true))
                    .param("source",mapped(accounts,optionalId(row,"source_id")))
                    .param("destination",mapped(accounts,optionalId(row,"destination_id")))
                    .param("category",mapped(categories,optionalId(row,"category_id")))
                    .param("first",date(row,"first_date",false)).param("next",date(row,"next_date",false))
                    .param("frequency",string(row,"frequency",8,false)).param("days",integer(row,"reminder_days"))
                    .param("auto",bool(row,"auto_post")).param("paused",bool(row,"paused"))
                    .param("error",string(row,"last_error",255,true)).update();
            plans.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("recurringPlans"))if(optionalId(row,"replaces_plan_id")!=null)
            jdbc.sql("UPDATE recurring_plans SET replaces_plan_id=:old WHERE user_id=:user AND id=:new")
                    .param("old",mapped(plans,optionalId(row,"replaces_plan_id")))
                    .param("user",user).param("new",mapped(plans,id(row,"id"))).update();
        for(JsonNode row:snapshot.path("recurringOccurrences"))jdbc.sql("INSERT INTO recurring_occurrences(plan_id,due_date,action,transaction_id) VALUES(:plan,:due,:action,:transaction)")
                .param("plan",mapped(plans,id(row,"plan_id"))).param("due",date(row,"due_date",false))
                .param("action",string(row,"action",6,false))
                .param("transaction",mapped(transactions,optionalId(row,"transaction_id"))).update();
        Map<Long,Long> friends=new HashMap<>(),groups=new HashMap<>(),shared=new HashMap<>();
        for(JsonNode row:snapshot.path("friends")){
            jdbc.sql("INSERT INTO friends(owner_id,name,email,phone,archived,created_at,updated_at) VALUES(:user,:name,:email,:phone,:archived,:created,:updated)")
                    .param("user",user).param("name",string(row,"name",120,false))
                    .param("email",string(row,"email",254,true)).param("phone",string(row,"phone",20,true))
                    .param("archived",bool(row,"archived")).param("created",time(row,"created_at",false))
                    .param("updated",time(row,"updated_at",false)).update();
            friends.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("groups")){
            jdbc.sql("INSERT INTO expense_groups(owner_id,name,description,archived,created_at,updated_at) VALUES(:user,:name,:description,:archived,:created,:updated)")
                    .param("user",user).param("name",string(row,"name",120,false))
                    .param("description",string(row,"description",500,true)).param("archived",bool(row,"archived"))
                    .param("created",time(row,"created_at",false)).param("updated",time(row,"updated_at",false)).update();
            groups.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("groupMembers"))jdbc.sql("INSERT INTO expense_group_members(group_id,friend_id,active,joined_at) VALUES(:group,:friend,:active,:joined)")
                .param("group",mapped(groups,id(row,"group_id"))).param("friend",mapped(friends,id(row,"friend_id")))
                .param("active",bool(row,"active")).param("joined",time(row,"joined_at",false)).update();
        for(JsonNode row:snapshot.path("sharedExpenses")){
            jdbc.sql("INSERT INTO shared_expenses(owner_id,group_id,title,description,amount,spent_at,paid_by_friend_id,source_transaction_id,category_id,split_mode,voided,created_at,updated_at) "+
                    "VALUES(:user,:group,:title,:description,:amount,:spent,:payer,:source,:category,:mode,:voided,:created,:updated)")
                    .param("user",user).param("group",mapped(groups,id(row,"group_id")))
                    .param("title",string(row,"title",120,false)).param("description",string(row,"description",500,true))
                    .param("amount",amount(row,"amount",true)).param("spent",time(row,"spent_at",false))
                    .param("payer",mapped(friends,optionalId(row,"paid_by_friend_id")))
                    .param("source",mapped(transactions,optionalId(row,"source_transaction_id")))
                    .param("category",mapped(categories,optionalId(row,"category_id")))
                    .param("mode",string(row,"split_mode",12,true)).param("voided",bool(row,"voided"))
                    .param("created",time(row,"created_at",false)).param("updated",time(row,"updated_at",false)).update();
            shared.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("sharedSplits")){
            Long friend=optionalId(row,"friend_id"),mappedFriend=mapped(friends,friend);
            jdbc.sql("INSERT INTO shared_expense_splits(shared_expense_id,friend_id,participant_key,amount,created_at) VALUES(:expense,:friend,:key,:amount,:created)")
                    .param("expense",mapped(shared,id(row,"shared_expense_id"))).param("friend",mappedFriend)
                    .param("key",mappedFriend==null?"OWNER":"FRIEND:"+mappedFriend)
                    .param("amount",amount(row,"amount",true)).param("created",time(row,"created_at",false)).update();
        }
        for(JsonNode row:snapshot.path("groupSettlements"))jdbc.sql("INSERT INTO group_settlements(owner_id,group_id,from_friend_id,to_friend_id,amount,note,settled_at,voided,created_at,client_request_id,linked_transaction_id) "+
                "VALUES(:user,:group,:from,:to,:amount,:note,:settled,:voided,:created,:key,:cash)")
                .param("user",user).param("group",mapped(groups,id(row,"group_id")))
                .param("from",mapped(friends,optionalId(row,"from_friend_id")))
                .param("to",mapped(friends,optionalId(row,"to_friend_id")))
                .param("amount",amount(row,"amount",true)).param("note",string(row,"note",255,true))
                .param("settled",time(row,"settled_at",false)).param("voided",bool(row,"voided"))
                .param("created",time(row,"created_at",false))
                .param("cash",mapped(transactions,optionalId(row,"linked_transaction_id")))
                .param("key",UUID.nameUUIDFromBytes(("restore-settlement|"+user+"|"+id(row,"id")).getBytes(StandardCharsets.UTF_8)).toString()).update();
        Map<Long,Long> captures=new HashMap<>();
        for(JsonNode row:snapshot.path("upiReviews")){
            jdbc.sql("INSERT INTO upi_captures(user_id,client_event_id,amount,direction,counterparty,occurred_at,received_at,reference_id,status,reviewed_at,linked_transaction_id,source_package) "+
                    "VALUES(:user,:event,:amount,:direction,:counterparty,:occurred,:received,:reference,:status,:reviewed,:transaction,:source)")
                    .param("user",user).param("event",string(row,"client_event_id",36,false))
                    .param("amount",amount(row,"amount",true)).param("direction",string(row,"direction",8,false))
                    .param("counterparty",string(row,"counterparty",120,true))
                    .param("occurred",time(row,"occurred_at",false)).param("received",time(row,"received_at",false))
                    .param("reference",string(row,"reference_id",80,true)).param("status",string(row,"status",20,false))
                    .param("reviewed",time(row,"reviewed_at",true))
                    .param("transaction",mapped(transactions,optionalId(row,"linked_transaction_id")))
                    .param("source",string(row,"source_package",180,false)).update();
            captures.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("upiReviews"))if(optionalId(row,"possible_duplicate_of_capture_id")!=null)
            jdbc.sql("UPDATE upi_captures SET possible_duplicate_of_capture_id=:duplicate WHERE id=:id AND user_id=:user")
                    .param("duplicate",mapped(captures,id(row,"possible_duplicate_of_capture_id")))
                    .param("id",mapped(captures,id(row,"id"))).param("user",user).update();
        for(JsonNode row:snapshot.path("receipts"))jdbc.sql("INSERT INTO receipt_attachments(transaction_id,shared_expense_id,upi_capture_id,media_type,image) VALUES(:transaction,:expense,:capture,:type,:image)")
                .param("transaction",mapped(transactions,optionalId(row,"transaction_id")))
                .param("expense",mapped(shared,optionalId(row,"shared_expense_id")))
                .param("capture",mapped(captures,optionalId(row,"upi_capture_id")))
                .param("type",string(row,"media_type",16,false)).param("image",receiptImage(row)).update();
        for(JsonNode row:snapshot.path("statementPostedRows"))jdbc.sql("INSERT INTO statement_posted_rows(user_id,account_id,row_hash,transaction_id,created_at,match_kind,unlinked_at,unlink_revision,unlink_request_id,unlink_note) VALUES(:user,:account,:hash,:transaction,:created,:kind,:unlinked,:revision,:request,:note)")
                .param("user",user).param("account",mapped(accounts,id(row,"account_id")))
                .param("hash",string(row,"row_hash",64,false))
                .param("transaction",mapped(transactions,id(row,"transaction_id")))
                .param("created",time(row,"created_at",false))
                .param("kind",snapshot.path("version").asInt()>=13?string(row,"match_kind",8,false):"POSTED")
                .param("unlinked",snapshot.path("version").asInt()>=14?time(row,"unlinked_at",true):null)
                .param("revision",snapshot.path("version").asInt()>=14 && row.path("unlink_revision").isIntegralNumber()?
                        row.path("unlink_revision").asLong():null)
                .param("request",snapshot.path("version").asInt()>=14?string(row,"unlink_request_id",36,true):null)
                .param("note",snapshot.path("version").asInt()>=14?string(row,"unlink_note",255,true):null).update();
        for(JsonNode row:snapshot.path("statementRelinks"))jdbc.sql("INSERT INTO statement_relinks(user_id,account_id,row_hash,previous_transaction_id,transaction_id,reviewed_revision,request_id,created_at) " +
                "VALUES(:user,:account,:hash,:previous,:transaction,:revision,:request,:created)")
                .param("user",user).param("account",mapped(accounts,id(row,"account_id")))
                .param("hash",string(row,"row_hash",64,false))
                .param("previous",mapped(transactions,id(row,"previous_transaction_id")))
                .param("transaction",mapped(transactions,id(row,"transaction_id")))
                .param("revision",row.path("reviewed_revision").asLong())
                .param("request",UUID.nameUUIDFromBytes(("restore-statement-relink|"+user+"|"+
                        id(row,"account_id")+"|"+string(row,"row_hash",64,false)).getBytes(StandardCharsets.UTF_8)).toString())
                .param("created",time(row,"created_at",false)).update();
        jdbc.sql("UPDATE backup_restore_grants SET consumed_at=UTC_TIMESTAMP(6) WHERE token_hash=:token")
                .param("token",hash(token)).update();
        Map<String,Integer> restored=new LinkedHashMap<>();
        for(String section:SUPPORTED)restored.put(section,snapshot.path(section).size());
        return new Result("RESTORED",restored);
    }
    private long lastId(){return jdbc.sql("SELECT LAST_INSERT_ID()").query(Long.class).single();}
    private static Long mapped(Map<Long,Long> ids,Long original){if(original==null)return null;
        Long result=ids.get(original);if(result==null)throw invalid("Backup contains an invalid link");return result;
    }
}
