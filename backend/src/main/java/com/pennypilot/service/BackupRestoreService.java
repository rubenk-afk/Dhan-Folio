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
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Base64;

/** Restores supported linked ledger records into an empty account. Every other populated section fails closed. */
@Service
public class BackupRestoreService {
    private static final Set<String> SUPPORTED=Set.of("accounts","categories","transactions","refunds","budgets",
            "reconciliations","loans","loanEvents","savingsGoals","currencyTransfers","recurringPlans",
            "recurringOccurrences","receipts","statementPostedRows");
    private static final String[] SECTIONS={"accounts","categories","transactions","refunds","budgets",
            "reconciliations","loans","loanEvents","savingsGoals","currencyTransfers","recurringPlans",
            "recurringOccurrences","friends","groups","groupMembers","sharedExpenses","sharedSplits",
            "groupSettlements","upiReviews","receipts","statementPostedRows"};
    private static final Set<String> CURRENCIES=Set.of("INR","USD","EUR","GBP","AED");
    private static final Map<String,Set<String>> RESTORED_FIELDS=Map.ofEntries(
            Map.entry("accounts",Set.of("id","name","type","archived","balance","opening_balance","currency","provider","created_at")),
            Map.entry("categories",Set.of("id","name","type","archived")),
            Map.entry("transactions",Set.of("id","type","amount","category_id","source_account_id","destination_account_id",
                    "description","merchant","note","payment_source","occurred_at","created_at","revision","deleted_at")),
            Map.entry("refunds",Set.of("id","original_transaction_id","account_id","amount","reason","created_at")),
            Map.entry("budgets",Set.of("id","category_id","limit_amount","budget_year","budget_month","rollover_mode",
                    "period_start","period_end","planned_amount")),
            Map.entry("reconciliations",Set.of("id","account_id","before_balance","after_balance","note","created_at")),
            Map.entry("loans",Set.of("id","opening_account_id","direction","party","principal","outstanding","currency","created_at")),
            Map.entry("loanEvents",Set.of("id","loan_id","account_id","kind","amount","account_delta","balance_after","created_at")),
            Map.entry("savingsGoals",Set.of("id","account_id","name","target_amount","archived","created_at")),
            Map.entry("currencyTransfers",Set.of("id","source_account_id","destination_account_id","source_currency",
                    "destination_currency","source_amount","destination_amount","rate","source_fee","rate_source","created_at")),
            Map.entry("recurringPlans",Set.of("id","title","type","amount","source_id","destination_id","category_id",
                    "first_date","next_date","frequency","reminder_days","auto_post","paused","last_error")),
            Map.entry("recurringOccurrences",Set.of("plan_id","due_date","action","transaction_id")),
            Map.entry("receipts",Set.of("id","transaction_id","shared_expense_id","upi_capture_id","media_type","image")),
            Map.entry("statementPostedRows",Set.of("account_id","row_hash","transaction_id","created_at")));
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
    private static BigDecimal rate(JsonNode row){
        String raw=string(row,"rate",32,false);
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
    private static Timestamp time(JsonNode row,String field,boolean optional){
        String value=string(row,field,50,optional);if(value==null)return null;
        try{Instant parsed=Instant.parse(value);int year=parsed.atOffset(ZoneOffset.UTC).getYear();
            if(year<1000 || year>9999)throw invalid("Invalid backup time: "+field);
            return Timestamp.from(parsed);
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

    /** Validate every supported row before the first insert, including the final account balance equation. */
    static void validateRestorable(JsonNode root){
        EncryptedBackupService.validate(root);
        if(root.path("version").asInt()!=2)throw conflict("This older backup lacks statement posting history; create a new backup before restoring");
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
            if(source!=null && !currency.equals(accountCurrencies.get(source)))throw invalid("Transaction source currency differs");
            if(destination!=null && !currency.equals(accountCurrencies.get(destination)))throw invalid("Transaction destination currency differs");
            string(row,"description",255,true);string(row,"merchant",120,true);string(row,"note",500,true);
            if(!"MANUAL".equals(string(row,"payment_source",12,false)))throw conflict("UPI linked transactions are not restorable yet");
            time(row,"occurred_at",false);time(row,"created_at",false);
            if(!row.path("revision").isIntegralNumber() || row.path("revision").asLong()<0)throw invalid("Invalid transaction revision");
            Timestamp deleted=time(row,"deleted_at",true);
            if(deleted==null){if(source!=null)add(totals,source,value.negate());if(destination!=null)add(totals,destination,value);}
            transactions.put(transaction,row);
        }
        Map<Long,BigDecimal> refunded=new HashMap<>();
        for(JsonNode row:root.path("refunds")){
            long transaction=id(row,"original_transaction_id"),account=id(row,"account_id");
            JsonNode original=transactions.get(transaction);if(original==null || !"EXPENSE".equals(original.path("type").asText()) ||
                    original.path("deleted_at").isString() || id(original,"source_account_id")!=account)
                throw invalid("Invalid refund original purchase");
            BigDecimal value=amount(row,"amount",true);string(row,"reason",255,true);time(row,"created_at",false);
            refunded.merge(transaction,value,BigDecimal::add);add(totals,account,value);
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
        Map<Long,JsonNode> loans=new HashMap<>();Map<Long,BigDecimal> repayments=new HashMap<>();Set<Long> opened=new HashSet<>();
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
            String kind=string(row,"kind",8,false);oneOf(kind,"loan event kind",Set.of("OPEN","REPAY"));
            BigDecimal value=amount(row,"amount",true),delta=signedAmount(row,"account_delta");
            amount(row,"balance_after",false);
            Timestamp eventTime=time(row,"created_at",false);
            if(eventTime.before(time(parent,"created_at",false)))throw invalid("Loan event predates its loan");
            String direction=parent.path("direction").asText();
            BigDecimal expected=("LENT".equals(direction)=="OPEN".equals(kind))?value.negate():value;
            if(delta.compareTo(expected)!=0)throw invalid("Loan event account movement differs from principal");
            if("OPEN".equals(kind)){
                if(!opened.add(loan) || value.compareTo(amount(parent,"principal",true))!=0 ||
                        account!=id(parent,"opening_account_id"))throw invalid("Loan opening event differs from principal");
            }else{
                if(!opened.contains(loan))throw invalid("Loan repayment predates opening");
                repayments.merge(loan,value,BigDecimal::add);
            }
            add(totals,account,delta);
        }
        for(var entry:loans.entrySet()){
            long loan=entry.getKey();JsonNode row=entry.getValue();
            if(!opened.contains(loan) || amount(row,"principal",true).subtract(repayments.getOrDefault(loan,BigDecimal.ZERO))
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
                        !time(entry,"occurred_at",false).toInstant().atZone(RecurringService.ZONE).toLocalDate().equals(due.toLocalDate()) ||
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
        Set<Long> receiptTargets=new HashSet<>();
        for(JsonNode row:root.path("receipts")){
            Long transaction=optionalId(row,"transaction_id");
            if(transaction==null || optionalId(row,"shared_expense_id")!=null || optionalId(row,"upi_capture_id")!=null ||
                    !receiptTargets.add(transaction))throw conflict("Only one receipt per manual transaction can be restored");
            receiptImage(row);
        }
        for(JsonNode row:root.path("statementPostedRows")){
            long account=id(row,"account_id"),transaction=id(row,"transaction_id");
            JsonNode entry=transactions.get(transaction);String fingerprint=string(row,"row_hash",64,false);
            if(!fingerprint.matches("[0-9a-f]{64}") || entry==null ||
                    !("EXPENSE".equals(entry.path("type").asText()) && optionalId(entry,"source_account_id")!=null &&
                            optionalId(entry,"source_account_id")==account ||
                      "INCOME".equals(entry.path("type").asText()) && optionalId(entry,"destination_account_id")!=null &&
                            optionalId(entry,"destination_account_id")==account) ||
                    !currency.equals(accountCurrencies.get(account)))throw invalid("Invalid posted statement row link");
            time(row,"created_at",false);
        }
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
            jdbc.sql("INSERT INTO transactions(user_id,type,amount,category_id,source_account_id,destination_account_id,description,merchant,note,payment_source,occurred_at,created_at,revision,deleted_at) "+
                    "VALUES(:user,:type,:amount,:category,:source,:destination,:description,:merchant,:note,:payment,:occurred,:created,:revision,:deleted)")
                    .param("user",user).param("type",string(row,"type",20,false)).param("amount",amount(row,"amount",true))
                    .param("category",mapped(categories,optionalId(row,"category_id")))
                    .param("source",mapped(accounts,optionalId(row,"source_account_id")))
                    .param("destination",mapped(accounts,optionalId(row,"destination_account_id")))
                    .param("description",string(row,"description",255,true)).param("merchant",string(row,"merchant",120,true))
                    .param("note",string(row,"note",500,true)).param("payment","MANUAL")
                    .param("occurred",time(row,"occurred_at",false)).param("created",time(row,"created_at",false))
                    .param("revision",row.path("revision").asLong()).param("deleted",time(row,"deleted_at",true)).update();
            transactions.put(id(row,"id"),lastId());
        }
        for(JsonNode row:snapshot.path("refunds"))jdbc.sql("INSERT INTO refunds(user_id,original_transaction_id,account_id,amount,reason,created_at) VALUES(:user,:transaction,:account,:amount,:reason,:created)")
                .param("user",user).param("transaction",mapped(transactions,id(row,"original_transaction_id")))
                .param("account",mapped(accounts,id(row,"account_id"))).param("amount",amount(row,"amount",true))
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
        for(JsonNode row:snapshot.path("loanEvents"))jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,created_at) "+
                "VALUES(:loan,:user,:account,:key,:fingerprint,:kind,:amount,:delta,:balance,:created)")
                .param("loan",mapped(loans,id(row,"loan_id"))).param("user",user)
                .param("account",mapped(accounts,id(row,"account_id")))
                .param("key",UUID.nameUUIDFromBytes(("restore-loan-event|"+user+"|"+id(row,"id")).getBytes(StandardCharsets.UTF_8)).toString())
                .param("fingerprint",hash(json.writeValueAsString(row)))
                .param("kind",string(row,"kind",8,false)).param("amount",amount(row,"amount",true))
                .param("delta",signedAmount(row,"account_delta")).param("balance",amount(row,"balance_after",false))
                .param("created",time(row,"created_at",false)).update();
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
        for(JsonNode row:snapshot.path("recurringOccurrences"))jdbc.sql("INSERT INTO recurring_occurrences(plan_id,due_date,action,transaction_id) VALUES(:plan,:due,:action,:transaction)")
                .param("plan",mapped(plans,id(row,"plan_id"))).param("due",date(row,"due_date",false))
                .param("action",string(row,"action",6,false))
                .param("transaction",mapped(transactions,optionalId(row,"transaction_id"))).update();
        for(JsonNode row:snapshot.path("receipts"))jdbc.sql("INSERT INTO receipt_attachments(transaction_id,media_type,image) VALUES(:transaction,:type,:image)")
                .param("transaction",mapped(transactions,id(row,"transaction_id")))
                .param("type",string(row,"media_type",16,false)).param("image",receiptImage(row)).update();
        for(JsonNode row:snapshot.path("statementPostedRows"))jdbc.sql("INSERT INTO statement_posted_rows(user_id,account_id,row_hash,transaction_id,created_at) VALUES(:user,:account,:hash,:transaction,:created)")
                .param("user",user).param("account",mapped(accounts,id(row,"account_id")))
                .param("hash",string(row,"row_hash",64,false))
                .param("transaction",mapped(transactions,id(row,"transaction_id")))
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
