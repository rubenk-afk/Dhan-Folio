package com.pennypilot.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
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

/** Restores the supported core ledger into an empty account. Every other populated section fails closed. */
@Service
public class BackupRestoreService {
    private static final Set<String> SUPPORTED=Set.of("accounts","categories","transactions","refunds","budgets");
    private static final String[] SECTIONS={"accounts","categories","transactions","refunds","budgets",
            "reconciliations","loans","loanEvents","savingsGoals","currencyTransfers","recurringPlans",
            "recurringOccurrences","friends","groups","groupMembers","sharedExpenses","sharedSplits",
            "groupSettlements","upiReviews","receipts"};
    private static final Set<String> CURRENCIES=Set.of("INR","USD","EUR","GBP","AED");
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
        for(String section:SECTIONS)if(!SUPPORTED.contains(section) && !root.path(section).isEmpty())
            throw conflict("This backup contains "+section+"; restoring that section is not supported yet");
        JsonNode profile=root.path("profile");String currency=string(profile,"ledger_currency",3,false);
        oneOf(currency,"ledger currency",CURRENCIES);
        if(root.path("accounts").isEmpty())throw conflict("This backup has no ledger accounts to restore");
        string(profile,"name",255,false);
        oneOf(string(profile,"reimbursement_mode",16,false),"reimbursement mode",Set.of("CASH_BASED","PERSONAL_SHARE"));
        bool(profile,"hide_balances");
        Map<Long,BigDecimal> totals=new LinkedHashMap<>();Map<Long,String> accountCurrencies=new HashMap<>();
        Map<Long,String> categoryTypes=new HashMap<>();Map<Long,JsonNode> transactions=new HashMap<>();
        for(JsonNode row:root.path("accounts")){
            long account=id(row,"id");
            string(row,"name",255,false);oneOf(string(row,"type",20,false),"account type",Set.of("BANK","CASH","CREDIT_CARD","OTHER","WALLET"));
            bool(row,"archived");String accountCurrency=string(row,"currency",3,false);oneOf(accountCurrency,"account currency",CURRENCIES);
            string(row,"provider",120,true);time(row,"created_at",true);
            totals.put(account,amount(row,"opening_balance",false));amount(row,"balance",false);
            accountCurrencies.put(account,accountCurrency);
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
