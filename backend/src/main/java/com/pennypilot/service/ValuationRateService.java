package com.pennypilot.service;

import com.pennypilot.util.RequestFingerprint;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ValuationRateService {
    public static final ZoneId ZONE=ZoneId.of("Asia/Kolkata");
    public static final int FRESH_DAYS=7;
    private static final java.util.Set<String> CURRENCIES=java.util.Set.of("INR","USD","EUR","GBP","AED");
    private final JdbcClient jdbc;
    public ValuationRateService(JdbcClient jdbc){this.jdbc=jdbc;}
    public record Submit(UUID requestId,String currency,LocalDate rateDate,BigDecimal ledgerPerUnit){}
    public record Rate(long id,String currency,String ledgerCurrency,String ledgerPerUnit,LocalDate rateDate,Instant recordedAt){}
    private static ResponseStatusException bad(String reason){return new ResponseStatusException(HttpStatus.BAD_REQUEST,reason);}
    private static ResponseStatusException conflict(String reason){return new ResponseStatusException(HttpStatus.CONFLICT,reason);}
    public static void validateRate(BigDecimal value){
        if(value==null || value.signum()<=0 || value.scale()>12 || value.precision()-value.scale()>12)
            throw bad("Enter a positive manual rate with at most 12 decimals and 12 integer digits");
    }
    @Transactional
    public long record(long user,Submit input){
        if(input==null || input.requestId()==null || input.rateDate()==null ||
                input.rateDate().isAfter(LocalDate.now(ZONE)))throw bad("Choose a dated rate no later than today");
        validateRate(input.ledgerPerUnit());
        String ledger=jdbc.sql("SELECT ledger_currency FROM users WHERE id=:user FOR UPDATE")
                .param("user",user).query(String.class).optional()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if(!CURRENCIES.contains(input.currency()) || input.currency().equals(ledger))
            throw bad("Choose a supported foreign currency different from your ledger currency");
        String fingerprint=RequestFingerprint.of(input.currency(),ledger,input.rateDate(),input.ledgerPerUnit().stripTrailingZeros());
        var existing=jdbc.sql("SELECT id,fingerprint FROM fx_valuation_rates WHERE user_id=:user AND request_id=:key")
                .param("user",user).param("key",input.requestId().toString())
                .query((r,n)->new String[]{r.getString(1),r.getString(2)}).optional().orElse(null);
        if(existing!=null){
            if(!existing[1].equals(fingerprint))throw conflict("Request ID was used for a different valuation rate");
            return Long.parseLong(existing[0]);
        }
        jdbc.sql("INSERT INTO fx_valuation_rates(user_id,currency,ledger_currency,ledger_per_unit,rate_date,request_id,fingerprint,created_at) "+
                "VALUES(:user,:currency,:ledger,:rate,:date,:key,:fingerprint,:created)")
                .param("user",user).param("currency",input.currency()).param("ledger",ledger)
                .param("rate",input.ledgerPerUnit()).param("date",input.rateDate())
                .param("key",input.requestId().toString()).param("fingerprint",fingerprint)
                .param("created",LocalDateTime.ofInstant(Instant.now(),ZoneOffset.UTC)).update();
        return jdbc.sql("SELECT LAST_INSERT_ID()").query(Long.class).single();
    }
    @Transactional(readOnly=true)
    public List<Rate> history(long user){
        return jdbc.sql("SELECT id,currency,ledger_currency,ledger_per_unit,rate_date,created_at FROM fx_valuation_rates "+
                "WHERE user_id=:user ORDER BY rate_date DESC,id DESC LIMIT 100")
                .param("user",user).query((r,n)->new Rate(r.getLong(1),r.getString(2),r.getString(3),
                        r.getBigDecimal(4).stripTrailingZeros().toPlainString(),r.getDate(5).toLocalDate(),
                        r.getObject(6,LocalDateTime.class).toInstant(ZoneOffset.UTC))).list();
    }
    @Transactional(readOnly=true)
    public Map<String,Rate> latest(long user){
        return jdbc.sql("""
                SELECT id,currency,ledger_currency,ledger_per_unit,rate_date,created_at FROM (
                  SELECT id,currency,ledger_currency,ledger_per_unit,rate_date,created_at,
                         ROW_NUMBER() OVER(PARTITION BY currency ORDER BY rate_date DESC,id DESC) AS rn
                  FROM fx_valuation_rates WHERE user_id=:user AND rate_date<=:today
                ) ranked WHERE rn=1
                """).param("user",user).param("today",LocalDate.now(ZONE))
                .query((r,n)->new Rate(r.getLong(1),r.getString(2),r.getString(3),
                        r.getBigDecimal(4).stripTrailingZeros().toPlainString(),r.getDate(5).toLocalDate(),
                        r.getObject(6,LocalDateTime.class).toInstant(ZoneOffset.UTC)))
                .list().stream().collect(Collectors.toMap(Rate::currency,Function.identity()));
    }
}
