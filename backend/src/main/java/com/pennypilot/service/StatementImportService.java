package com.pennypilot.service;

import com.pennypilot.dto.CreateTransactionRequest;
import com.pennypilot.entity.TransactionType;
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
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Short-lived server-owned review. Confirmations post atomically and bank-row fingerprints prevent reimport. */
@Service
public class StatementImportService {
    private static final ZoneId BANK_ZONE=ZoneId.of("Asia/Kolkata");
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final TransactionService transactions;
    public StatementImportService(JdbcClient jdbc,JsonMapper json,TransactionService transactions){
        this.jdbc=jdbc;this.json=json;this.transactions=transactions;
    }
    public record InputRow(LocalDate date,String description,BigDecimal debit,BigDecimal credit){}
    public record Input(long accountId,List<InputRow> rows){}
    private record Row(int line,LocalDate date,String description,String side,BigDecimal amount,String hash){}
    public record ReviewedRow(int line,LocalDate date,String description,String side,String type,BigDecimal amount,String status){}
    public record Preview(String reviewToken,long accountId,String accountName,String currency,List<ReviewedRow> rows,String message){}
    public record Selection(int line,String type,Long categoryId){}
    public record Confirm(String reviewToken,List<Selection> selections){}
    public record Posted(int line,long transactionId){}
    public record Result(String status,List<Posted> posted){}
    private record Account(long id,String name,String currency,String ledgerCurrency,boolean archived,String type){}
    private record Batch(long user,long account,String rowsJson,Instant expires,String selectionHash,String resultJson){}
    private static ResponseStatusException invalid(String reason){return new ResponseStatusException(HttpStatus.BAD_REQUEST,reason);}
    private static ResponseStatusException conflict(String reason){return new ResponseStatusException(HttpStatus.CONFLICT,reason);}
    private static String hash(String text){
        try{return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private Account account(long user,long id){
        return jdbc.sql("SELECT a.id,a.name,a.currency,u.ledger_currency,a.archived,a.type FROM accounts a JOIN users u ON u.id=a.user_id WHERE a.id=:id AND a.user_id=:user")
                .param("id",id).param("user",user).query((rs,n)->new Account(rs.getLong(1),rs.getString(2),rs.getString(3),
                        rs.getString(4),rs.getBoolean(5),rs.getString(6))).optional()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Account not found"));
    }
    private static void supported(Account account){
        if(account.archived() || "CREDIT_CARD".equals(account.type()) || !account.currency().equals(account.ledgerCurrency()))
            throw conflict("Statement posting requires an active ledger-currency account");
    }
    private static BigDecimal validAmount(BigDecimal value){
        if(value==null || value.signum()<=0 || value.scale()>2 || value.scale()<0 || value.precision()-value.scale()>17)
            throw invalid("Statement row amount must be positive with at most two decimal places");
        return value.setScale(2);
    }
    private static String matchKey(Row row){return row.date()+"|"+row.side()+"|"+row.amount().toPlainString();}
    private static String canonicalDescription(String text){return text.trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);}
    private static Row row(int line,InputRow input){
        if(input==null || input.date()==null || input.date().isBefore(LocalDate.of(1900,1,1)) ||
                input.date().isAfter(LocalDate.now(BANK_ZONE)))throw invalid("Invalid statement date on row "+line);
        String description=input.description()==null?"":input.description().trim();
        if(description.isBlank() || description.length()>255)throw invalid("Invalid statement description on row "+line);
        if((input.debit()==null)==(input.credit()==null))throw invalid("Use either debit or credit on row "+line);
        String side=input.debit()!=null?"DEBIT":"CREDIT";
        BigDecimal amount=validAmount(input.debit()!=null?input.debit():input.credit());
        String fingerprint=hash(input.date()+"|"+side+"|"+amount.toPlainString()+"|"+canonicalDescription(description));
        return new Row(line,input.date(),description,side,amount,fingerprint);
    }
    private static String type(Row row){return "DEBIT".equals(row.side())?"EXPENSE":"INCOME";}
    private List<Row> readRows(String rowsJson){
        try{
            JsonNode root=json.readTree(rowsJson);
            if(!root.isArray() || root.size()>500)throw new IllegalStateException("Invalid saved statement rows");
            List<Row> rows=new ArrayList<>();
            for(JsonNode node:root)rows.add(row(node.path("line").asInt(),new InputRow(
                    LocalDate.parse(node.path("date").asText()),node.path("description").asText(),
                    "DEBIT".equals(node.path("side").asText())?new BigDecimal(node.path("amount").asText()):null,
                    "CREDIT".equals(node.path("side").asText())?new BigDecimal(node.path("amount").asText()):null)));
            return rows;
        }catch(Exception invalid){throw new IllegalStateException("Stored statement review is invalid",invalid);}
    }
    private static Map<String,Integer> frequencies(List<Row> rows){
        Map<String,Integer> counts=new HashMap<>();for(Row row:rows)counts.merge(matchKey(row),1,Integer::sum);return counts;
    }
    private String status(long user,long account,Row row,Map<String,Integer> frequencies){
        if(frequencies.getOrDefault(matchKey(row),0)>1)return "AMBIGUOUS";
        if(jdbc.sql("SELECT transaction_id FROM statement_posted_rows WHERE user_id=:user AND account_id=:account AND row_hash=:hash")
                .param("user",user).param("account",account).param("hash",row.hash()).query(Long.class).optional().isPresent())
            return "ALREADY_POSTED";
        List<Long> matches=jdbc.sql("SELECT id FROM transactions WHERE user_id=:user AND deleted_at IS NULL AND type=:type AND amount=:amount "+
                "AND "+("DEBIT".equals(row.side())?"source_account_id":"destination_account_id")+"=:account "+
                "AND DATE(occurred_at + INTERVAL 330 MINUTE)=:date ORDER BY id LIMIT 2")
                .param("user",user).param("type",type(row)).param("amount",row.amount()).param("account",account)
                .param("date",java.sql.Date.valueOf(row.date())).query(Long.class).list();
        return matches.isEmpty()?"UNMATCHED":matches.size()==1?"POSSIBLE_MATCH":"AMBIGUOUS";
    }
    @Transactional
    public Preview preview(long user,Input input){
        if(input==null || input.accountId()<=0 || input.rows()==null || input.rows().isEmpty() || input.rows().size()>500)
            throw invalid("Review 1 to 500 statement rows at a time");
        Account account=account(user,input.accountId());supported(account);
        List<Row> rows=new ArrayList<>();for(int i=0;i<input.rows().size();i++)rows.add(row(i+2,input.rows().get(i)));
        Map<String,Integer> frequencies=frequencies(rows);
        List<ReviewedRow> reviewed=rows.stream().map(row->new ReviewedRow(row.line(),row.date(),row.description(),
                row.side(),type(row),row.amount(),status(user,account.id(),row,frequencies))).toList();
        String token=UUID.randomUUID().toString()+UUID.randomUUID();
        jdbc.sql("DELETE FROM statement_reviews WHERE expires_at < :cutoff")
                .param("cutoff",Timestamp.from(Instant.now().minusSeconds(30L*86400))).update();
        jdbc.sql("INSERT INTO statement_reviews(user_id,account_id,token_hash,rows_json,expires_at) VALUES(:user,:account,:token,:rows,:expires)")
                .param("user",user).param("account",account.id()).param("token",hash(token))
                .param("rows",json.writeValueAsString(rows)).param("expires",Timestamp.from(Instant.now().plusSeconds(900))).update();
        return new Preview(token,account.id(),account.name(),account.currency(),reviewed,
                "Only selected UNMATCHED rows can be posted. Matches, ambiguous rows and prior imports stay blocked.");
    }
    @Transactional
    public Result confirm(long user,Confirm input){
        if(input==null || input.reviewToken()==null || input.reviewToken().length()>100 || input.selections()==null ||
                input.selections().isEmpty() || input.selections().size()>50)throw invalid("Select 1 to 50 reviewed rows");
        jdbc.sql("SELECT id FROM users WHERE id=:user FOR UPDATE").param("user",user).query(Long.class)
                .optional().orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        Batch batch=jdbc.sql("SELECT user_id,account_id,rows_json,expires_at,selection_hash,result_json FROM statement_reviews WHERE token_hash=:token FOR UPDATE")
                .param("token",hash(input.reviewToken())).query((rs,n)->new Batch(rs.getLong(1),rs.getLong(2),rs.getString(3),
                        rs.getTimestamp(4).toInstant(),rs.getString(5),rs.getString(6))).optional()
                .orElseThrow(()->conflict("Statement review expired or missing"));
        if(batch.user()!=user)throw conflict("Statement review belongs to another account");
        if(input.selections().contains(null))throw invalid("Select valid reviewed rows");
        List<Selection> selected=input.selections().stream().sorted(Comparator.comparingInt(Selection::line)).toList();
        Set<Integer> lines=new HashSet<>();
        for(Selection selection:selected)if(selection==null || !lines.add(selection.line()) ||
                selection.categoryId()!=null && selection.categoryId()<=0)
            throw invalid("Select distinct reviewed rows and valid categories");
        String selectionHash=hash(json.writeValueAsString(selected));
        if(batch.selectionHash()!=null){
            if(!batch.selectionHash().equals(selectionHash))throw conflict("This review was already used with different rows");
            JsonNode saved=json.readTree(batch.resultJson());List<Posted> posts=new ArrayList<>();
            for(JsonNode item:saved.path("posted"))posts.add(new Posted(item.path("line").asInt(),item.path("transactionId").asLong()));
            return new Result("ALREADY_POSTED",posts);
        }
        if(batch.expires().isBefore(Instant.now()))throw conflict("Statement review expired; compare again");
        Account account=account(user,batch.account());supported(account);
        List<Row> rows=readRows(batch.rowsJson());Map<Integer,Row> byLine=new HashMap<>();
        for(Row row:rows)byLine.put(row.line(),row);
        Map<String,Integer> frequencies=frequencies(rows);
        List<Posted> posted=new ArrayList<>();
        for(Selection choice:selected){
            Row row=byLine.get(choice.line());
            if(row==null || !type(row).equals(choice.type()))throw invalid("Statement row type or line changed");
            if(!"UNMATCHED".equals(status(user,account.id(),row,frequencies)))
                throw conflict("Statement row now matches or duplicates ledger history; review again");
            CreateTransactionRequest request=new CreateTransactionRequest();
            request.setType(TransactionType.valueOf(type(row)));request.setAmount(row.amount());
            request.setDescription(row.description());request.setCategoryId(choice.categoryId());
            request.setOccurredAt(row.date().atTime(12,0).atZone(BANK_ZONE).toInstant());
            request.setNote("Imported from reviewed statement");
            request.setClientRequestId(UUID.nameUUIDFromBytes(("statement|"+user+"|"+account.id()+"|"+row.hash()).getBytes(StandardCharsets.UTF_8)));
            if("DEBIT".equals(row.side()))request.setSourceAccountId(account.id());
            else request.setDestinationAccountId(account.id());
            long transaction=transactions.createTransaction(user,request);
            jdbc.sql("INSERT INTO statement_posted_rows(user_id,account_id,row_hash,transaction_id,created_at) VALUES(:user,:account,:hash,:transaction,UTC_TIMESTAMP(6))")
                    .param("user",user).param("account",account.id()).param("hash",row.hash()).param("transaction",transaction).update();
            posted.add(new Posted(row.line(),transaction));
        }
        Result result=new Result("POSTED",posted);
        jdbc.sql("UPDATE statement_reviews SET consumed_at=UTC_TIMESTAMP(6),selection_hash=:selection,result_json=:result WHERE token_hash=:token")
                .param("selection",selectionHash).param("result",json.writeValueAsString(result))
                .param("token",hash(input.reviewToken())).update();
        return result;
    }
}
