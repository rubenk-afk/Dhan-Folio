package com.pennypilot.service;

import com.pennypilot.util.RequestFingerprint;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
public class FxTransferService {
    private static final BigDecimal MAX=new BigDecimal("99999999999999999.99");
    private final JdbcClient jdbc;
    public FxTransferService(JdbcClient jdbc){this.jdbc=jdbc;}
    public record Request(UUID requestId,Long sourceAccountId,Long destinationAccountId,BigDecimal sourceAmount,
                          BigDecimal destinationAmount,BigDecimal rate,BigDecimal sourceFee) {}
    public record Transfer(long id,long sourceAccountId,long destinationAccountId,String sourceCurrency,
                           String destinationCurrency,String sourceAmount,String destinationAmount,String rate,
                           String sourceFee,String rateSource,Instant createdAt) {}
    public record FeeTotal(String currency,String amount){}
    private record Account(long id,String currency,BigDecimal balance,String type,boolean archived) {}
    private static ResponseStatusException bad(String text){return new ResponseStatusException(HttpStatus.BAD_REQUEST,text);}
    private static ResponseStatusException conflict(String text){return new ResponseStatusException(HttpStatus.CONFLICT,text);}
    private static void amount(BigDecimal value,boolean zero){
        if(value==null || value.scale()>2 || value.precision()-value.scale()>17 || (zero?value.signum()<0:value.signum()<=0))
            throw bad("Enter exact positive amounts and a nonnegative source fee, with at most two decimals");
    }
    private Account account(long user,long id){
        var result=jdbc.sql("SELECT id,currency,balance,type,archived FROM accounts WHERE id=:id AND user_id=:user FOR UPDATE")
                .param("id",id).param("user",user)
                .query((r,n)->new Account(r.getLong(1),r.getString(2),r.getBigDecimal(3),r.getString(4),r.getBoolean(5)))
                .optional().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Account not found"));
        if(result.archived() || result.type().equals("CREDIT_CARD"))throw conflict("Account cannot be used for currency transfer");
        return result;
    }
    @Transactional
    public long create(long user,Request input){
        if(input==null || input.requestId()==null || input.sourceAccountId()==null || input.destinationAccountId()==null ||
                input.sourceAccountId().equals(input.destinationAccountId()))throw bad("Choose two different accounts");
        amount(input.sourceAmount(),false);amount(input.destinationAmount(),false);amount(input.sourceFee(),true);
        if(input.rate()==null || input.rate().signum()<=0 || input.rate().scale()>12 ||
                input.rate().precision()-input.rate().scale()>12)throw bad("Enter a positive manual rate with up to 12 decimals");
        if(input.sourceAmount().multiply(input.rate()).setScale(2,RoundingMode.HALF_UP).compareTo(input.destinationAmount())!=0)
            throw bad("Destination amount must equal source amount times the stated rate, rounded to two decimals");
        jdbc.sql("SELECT id FROM users WHERE id=:id FOR UPDATE").param("id",user).query(Long.class)
                .optional().orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"User not found"));
        String fingerprint=RequestFingerprint.of(input.sourceAccountId(),input.destinationAccountId(),
                input.sourceAmount().setScale(2),input.destinationAmount().setScale(2),input.rate().stripTrailingZeros(),input.sourceFee().setScale(2));
        var existing=jdbc.sql("SELECT id,fingerprint FROM fx_transfers WHERE user_id=:user AND request_id=:key")
                .param("user",user).param("key",input.requestId().toString())
                .query((r,n)->new String[]{r.getString(1),r.getString(2)}).optional().orElse(null);
        if(existing!=null){if(!existing[1].equals(fingerprint))throw conflict("Request ID used for different transfer details");return Long.parseLong(existing[0]);}
        long first=Math.min(input.sourceAccountId(),input.destinationAccountId()),second=Math.max(input.sourceAccountId(),input.destinationAccountId());
        Account a=account(user,first),b=account(user,second);
        Account source=a.id()==input.sourceAccountId()?a:b,destination=a.id()==input.destinationAccountId()?a:b;
        if(source.currency().equals(destination.currency()))throw bad("Use an ordinary transfer for the same currency");
        BigDecimal debit=input.sourceAmount().add(input.sourceFee());
        if(source.balance().compareTo(debit)<0)throw conflict("Insufficient source balance including fee");
        BigDecimal credited=destination.balance().add(input.destinationAmount());
        if(credited.compareTo(MAX)>0)throw conflict("Destination balance limit exceeded");
        jdbc.sql("UPDATE accounts SET balance=:balance WHERE id=:id").param("balance",source.balance().subtract(debit)).param("id",source.id()).update();
        jdbc.sql("UPDATE accounts SET balance=:balance WHERE id=:id").param("balance",credited).param("id",destination.id()).update();
        jdbc.sql("""
                INSERT INTO fx_transfers(user_id,source_account_id,destination_account_id,request_id,fingerprint,
                source_currency,destination_currency,source_amount,destination_amount,rate,source_fee,created_at)
                VALUES(:user,:source,:destination,:key,:fingerprint,:sourceCurrency,:destinationCurrency,
                :sourceAmount,:destinationAmount,:rate,:fee,:created)
                """).param("user",user).param("source",source.id()).param("destination",destination.id())
                .param("key",input.requestId().toString()).param("fingerprint",fingerprint)
                .param("sourceCurrency",source.currency()).param("destinationCurrency",destination.currency())
                .param("sourceAmount",input.sourceAmount()).param("destinationAmount",input.destinationAmount())
                .param("rate",input.rate()).param("fee",input.sourceFee())
                .param("created",LocalDateTime.ofInstant(Instant.now(),ZoneOffset.UTC)).update();
        return jdbc.sql("SELECT LAST_INSERT_ID()").query(Long.class).single();
    }
    @Transactional(readOnly=true)
    public List<Transfer> history(long user){
        return jdbc.sql("""
                SELECT id,source_account_id,destination_account_id,source_currency,destination_currency,
                source_amount,destination_amount,rate,source_fee,rate_source,created_at
                FROM fx_transfers WHERE user_id=:user ORDER BY id DESC LIMIT 100
                """).param("user",user).query((r,n)->new Transfer(r.getLong(1),r.getLong(2),r.getLong(3),r.getString(4),r.getString(5),
                r.getBigDecimal(6).toPlainString(),r.getBigDecimal(7).toPlainString(),r.getBigDecimal(8).toPlainString(),
                r.getBigDecimal(9).toPlainString(),r.getString(10),r.getObject(11,LocalDateTime.class).toInstant(ZoneOffset.UTC))).list();
    }
    @Transactional(readOnly=true)
    public List<FeeTotal> monthlyFees(long user,int year,int month){
        YearMonth period;
        try{period=YearMonth.of(year,month);}catch(Exception invalid){throw bad("Choose a valid fee month");}
        if(year<2000 || year>2100)throw bad("Choose a fee month between 2000 and 2100");
        var zone=ZoneId.of("Asia/Kolkata");
        LocalDateTime start=LocalDateTime.ofInstant(period.atDay(1).atStartOfDay(zone).toInstant(),ZoneOffset.UTC);
        LocalDateTime end=LocalDateTime.ofInstant(period.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant(),ZoneOffset.UTC);
        return jdbc.sql("SELECT source_currency,SUM(source_fee) FROM fx_transfers "+
                "WHERE user_id=:user AND created_at>=:start AND created_at<:end "+
                "GROUP BY source_currency HAVING SUM(source_fee)>0 ORDER BY source_currency")
                .param("user",user).param("start",start).param("end",end)
                .query((r,n)->new FeeTotal(r.getString(1),r.getBigDecimal(2).setScale(2).toPlainString())).list();
    }
}
