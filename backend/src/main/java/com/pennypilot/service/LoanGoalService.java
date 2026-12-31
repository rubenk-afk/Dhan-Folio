package com.pennypilot.service;

import com.pennypilot.util.RequestFingerprint;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
public class LoanGoalService {
    private static final BigDecimal MAX = new BigDecimal("99999999999999999.99");
    private final JdbcClient jdbc;
    public LoanGoalService(JdbcClient jdbc) { this.jdbc=jdbc; }

    public record OpenLoan(UUID requestId, Long accountId, String direction, String party, BigDecimal amount) {}
    public record RepayLoan(UUID requestId, Long accountId, BigDecimal amount) {}
    public record Loan(long id, String direction, String party, String currency, long openingAccountId,
                       BigDecimal principal, BigDecimal outstanding, Instant createdAt, boolean cancelled) {
        public String getExactPrincipal(){return principal.toPlainString();}
        public String getExactOutstanding(){return outstanding.toPlainString();}
    }
    public record LoanEvent(long id, long accountId, String kind, BigDecimal amount,
                            BigDecimal accountDelta, BigDecimal balanceAfter, Long reversesEventId, Instant createdAt) {
        public String getExactAmount(){return amount.toPlainString();}
    }
    public record Goal(long id, long accountId, String accountName, String name, BigDecimal target,
                       BigDecimal accountBalance, BigDecimal progress, boolean archived) {
        public String getExactTarget(){return target.toPlainString();}
        public String getExactProgress(){return progress.toPlainString();}
    }
    public record SaveGoal(Long accountId, String name, BigDecimal target) {}
    public record ReverseLoanEvent(UUID requestId) {}
    public record CorrectOpening(UUID requestId, Long expectedLastEventId,
                                 BigDecimal expectedPrincipal, BigDecimal newPrincipal) {}
    private record Account(long id, BigDecimal balance, String type, boolean archived) {}
    private record Existing(long loanId, String fingerprint) {}

    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
    private static ResponseStatusException missing(String what) { return new ResponseStatusException(HttpStatus.NOT_FOUND,what+" not found"); }
    private static ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT,message); }
    private static void positive(BigDecimal value) {
        if(value==null || value.signum()<=0 || value.scale()>2 || value.precision()-value.scale()>17) throw bad("Use a positive amount with at most two decimals");
    }
    private static String name(String value,String field) {
        if(value==null || value.isBlank() || value.trim().length()>120) throw bad("Enter a "+field+" of at most 120 characters");
        return value.trim();
    }
    private static LocalDateTime now() { return LocalDateTime.ofInstant(Instant.now(),ZoneOffset.UTC); }
    private long insertedId() { return jdbc.sql("SELECT LAST_INSERT_ID()").query(Long.class).single(); }
    private String lockUser(long userId) {
        return jdbc.sql("SELECT ledger_currency FROM users WHERE id=:id FOR UPDATE").param("id",userId)
                .query(String.class).optional().orElseThrow(()->missing("User"));
    }
    private Account account(long userId,long accountId) {
        var account=jdbc.sql("SELECT a.id,a.balance,a.type,a.archived,a.currency,u.ledger_currency FROM accounts a JOIN users u ON u.id=a.user_id WHERE a.id=:id AND a.user_id=:user FOR UPDATE")
                .param("id",accountId).param("user",userId)
                .query((r,n)->{
                    if(!r.getString(5).equals(r.getString(6)))throw conflict("Loan and goal accounts must use the ledger currency");
                    return new Account(r.getLong(1),r.getBigDecimal(2),r.getString(3),r.getBoolean(4));
                })
                .optional().orElseThrow(()->missing("Account"));
        if(account.archived() || account.type().equals("CREDIT_CARD")) throw conflict("Account cannot be used for loans or goals");
        return account;
    }
    private void balance(Account account,BigDecimal delta) {
        var after=account.balance().add(delta);
        if(after.signum()<0) throw conflict("Insufficient account balance");
        if(after.compareTo(MAX)>0) throw conflict("Account balance limit exceeded");
        jdbc.sql("UPDATE accounts SET balance=:balance WHERE id=:id").param("balance",after).param("id",account.id()).update();
    }
    private Existing replay(long userId,UUID key,String fingerprint) {
        var existing=jdbc.sql("SELECT loan_id,request_fingerprint FROM loan_events WHERE user_id=:user AND request_id=:key")
                .param("user",userId).param("key",key.toString())
                .query((r,n)->new Existing(r.getLong(1),r.getString(2))).optional().orElse(null);
        if(existing!=null && !existing.fingerprint().equals(fingerprint)) throw conflict("Request ID was used for different loan details");
        return existing;
    }
    private void active(long userId,long loanId) {
        if(jdbc.sql("SELECT id FROM loan_events WHERE user_id=:user AND loan_id=:loan AND kind='REVERSAL' " +
                        "AND reverses_event_id IN (SELECT id FROM loan_events WHERE user_id=:user AND loan_id=:loan AND kind='OPEN')")
                .param("user",userId).param("loan",loanId).query(Long.class).optional().isPresent())
            throw conflict("This loan opening was cancelled; record a new loan instead");
    }
    private void event(long userId,long loanId,long accountId,UUID key,String fingerprint,String kind,
                       BigDecimal amount,BigDecimal delta,BigDecimal balanceAfter) {
        jdbc.sql("""
                INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,created_at)
                VALUES(:loan,:user,:account,:key,:fingerprint,:kind,:amount,:delta,:balance,:created)
                """).param("loan",loanId).param("user",userId).param("account",accountId)
                .param("key",key.toString()).param("fingerprint",fingerprint).param("kind",kind)
                .param("amount",amount).param("delta",delta).param("balance",balanceAfter).param("created",now()).update();
    }
    @Transactional
    public long open(long userId,OpenLoan input) {
        if(input==null || input.requestId()==null || input.accountId()==null ||
                !("LENT".equals(input.direction()) || "BORROWED".equals(input.direction()))) throw bad("Invalid loan request");
        positive(input.amount());String party=name(input.party(),"person or lender");
        String currency=lockUser(userId);
        String fingerprint=RequestFingerprint.of("OPEN",input.accountId(),input.direction(),party,input.amount().setScale(2));
        var old=replay(userId,input.requestId(),fingerprint);if(old!=null)return old.loanId();
        Account account=account(userId,input.accountId());
        BigDecimal delta="LENT".equals(input.direction())?input.amount().negate():input.amount();
        balance(account,delta);
        jdbc.sql("""
                INSERT INTO loans(user_id,opening_account_id,direction,party,principal,outstanding,currency,created_at)
                VALUES(:user,:account,:direction,:party,:amount,:amount,:currency,:created)
                """).param("user",userId).param("account",account.id()).param("direction",input.direction())
                .param("party",party).param("amount",input.amount()).param("currency",currency).param("created",now()).update();
        long id=insertedId();
        event(userId,id,account.id(),input.requestId(),fingerprint,"OPEN",input.amount(),delta,account.balance().add(delta));
        return id;
    }
    @Transactional
    public long repay(long userId,long loanId,RepayLoan input) {
        if(input==null || input.requestId()==null || input.accountId()==null) throw bad("Invalid repayment request");
        positive(input.amount());lockUser(userId);
        String fingerprint=RequestFingerprint.of("REPAY",loanId,input.accountId(),input.amount().setScale(2));
        var old=replay(userId,input.requestId(),fingerprint);
        if(old!=null) {if(old.loanId()!=loanId)throw conflict("Request ID belongs to another loan");return loanId;}
        var loan=jdbc.sql("SELECT direction,outstanding FROM loans WHERE id=:id AND user_id=:user FOR UPDATE")
                .param("id",loanId).param("user",userId)
                .query((r,n)->new Object[]{r.getString(1),r.getBigDecimal(2)})
                .optional().orElseThrow(()->missing("Loan"));
        active(userId,loanId);
        BigDecimal outstanding=(BigDecimal)loan[1];
        if(input.amount().compareTo(outstanding)>0) throw conflict("Repayment exceeds outstanding principal");
        Account account=account(userId,input.accountId());
        BigDecimal delta="LENT".equals(loan[0])?input.amount():input.amount().negate();
        balance(account,delta);
        jdbc.sql("UPDATE loans SET outstanding=:value WHERE id=:id")
                .param("value",outstanding.subtract(input.amount())).param("id",loanId).update();
        event(userId,loanId,account.id(),input.requestId(),fingerprint,"REPAY",input.amount(),delta,account.balance().add(delta));
        return loanId;
    }
    @Transactional
    public long interest(long userId,long loanId,RepayLoan input) {
        if(input==null || input.requestId()==null || input.accountId()==null)throw bad("Invalid interest request");
        positive(input.amount());lockUser(userId);
        String fingerprint=RequestFingerprint.of("INTEREST",loanId,input.accountId(),input.amount().setScale(2));
        var old=replay(userId,input.requestId(),fingerprint);
        if(old!=null){if(old.loanId()!=loanId)throw conflict("Request ID belongs to another loan");return loanId;}
        String direction=jdbc.sql("SELECT direction FROM loans WHERE id=:id AND user_id=:user FOR UPDATE")
                .param("id",loanId).param("user",userId).query(String.class)
                .optional().orElseThrow(()->missing("Loan"));
        active(userId,loanId);
        Account account=account(userId,input.accountId());
        BigDecimal delta="LENT".equals(direction)?input.amount():input.amount().negate();
        balance(account,delta);
        event(userId,loanId,account.id(),input.requestId(),fingerprint,"INTEREST",input.amount(),delta,
                account.balance().add(delta));
        return loanId;
    }
    @Transactional
    public long reverse(long userId,long loanId,long eventId,ReverseLoanEvent input) {
        if(input==null || input.requestId()==null || eventId<=0)throw bad("Invalid reversal request");
        lockUser(userId);
        String fingerprint=RequestFingerprint.of("REVERSE",loanId,eventId);
        var old=replay(userId,input.requestId(),fingerprint);
        if(old!=null){if(old.loanId()!=loanId)throw conflict("Request ID belongs to another loan");return loanId;}
        var loan=jdbc.sql("SELECT principal,outstanding FROM loans WHERE id=:id AND user_id=:user FOR UPDATE")
                .param("id",loanId).param("user",userId)
                .query((r,n)->new BigDecimal[]{r.getBigDecimal(1),r.getBigDecimal(2)})
                .optional().orElseThrow(()->missing("Loan"));
        active(userId,loanId);
        var target=jdbc.sql("SELECT id,account_id,kind,amount,account_delta FROM loan_events WHERE id=:event AND loan_id=:loan AND user_id=:user FOR UPDATE")
                .param("event",eventId).param("loan",loanId).param("user",userId)
                .query((r,n)->new Object[]{r.getLong(1),r.getLong(2),r.getString(3),r.getBigDecimal(4),r.getBigDecimal(5)})
                .optional().orElseThrow(()->missing("Loan event"));
        if(!("REPAY".equals(target[2]) || "INTEREST".equals(target[2])))
            throw conflict("Only a repayment or interest entry can be reversed");
        boolean alreadyReversed=jdbc.sql("SELECT id FROM loan_events WHERE reverses_event_id=:target AND user_id=:user")
                .param("target",eventId).param("user",userId).query(Long.class).optional().isPresent();
        if(alreadyReversed)throw conflict("This loan entry has already been reversed");
        Account account=account(userId,(Long)target[1]);
        BigDecimal delta=((BigDecimal)target[4]).negate();
        balance(account,delta);
        if("REPAY".equals(target[2])) {
            BigDecimal restored=loan[1].add((BigDecimal)target[3]);
            if(restored.compareTo(loan[0])>0)throw conflict("Reversal would exceed original principal");
            jdbc.sql("UPDATE loans SET outstanding=:value WHERE id=:id")
                    .param("value",restored).param("id",loanId).update();
        }
        jdbc.sql("""
                INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,reverses_event_id,created_at)
                VALUES(:loan,:user,:account,:key,:fingerprint,'REVERSAL',:amount,:delta,:balance,:target,:created)
                """).param("loan",loanId).param("user",userId).param("account",account.id())
                .param("key",input.requestId().toString()).param("fingerprint",fingerprint)
                .param("amount",target[3]).param("delta",delta).param("balance",account.balance().add(delta))
                .param("target",eventId).param("created",now()).update();
        return loanId;
    }
    /** Undo an opening entered in error only before any repayment or interest exists. */
    @Transactional
    public long cancelOpening(long userId,long loanId,ReverseLoanEvent input) {
        if(input==null || input.requestId()==null)throw bad("Review the loan opening before cancelling it");
        lockUser(userId);
        String fingerprint=RequestFingerprint.of("CANCEL_OPEN",loanId);
        var old=replay(userId,input.requestId(),fingerprint);
        if(old!=null){if(old.loanId()!=loanId)throw conflict("Request ID belongs to another loan");return loanId;}
        var loan=jdbc.sql("SELECT opening_account_id,principal,outstanding FROM loans WHERE id=:loan AND user_id=:user FOR UPDATE")
                .param("loan",loanId).param("user",userId)
                .query((r,n)->new Object[]{r.getLong(1),r.getBigDecimal(2),r.getBigDecimal(3)})
                .optional().orElseThrow(()->missing("Loan"));
        var history=jdbc.sql("SELECT id,account_id,kind,amount,account_delta FROM loan_events WHERE loan_id=:loan AND user_id=:user ORDER BY id FOR UPDATE")
                .param("loan",loanId).param("user",userId)
                .query((r,n)->new Object[]{r.getLong(1),r.getLong(2),r.getString(3),r.getBigDecimal(4),r.getBigDecimal(5)})
                .list();
        if(history.size()!=1 || !"OPEN".equals(history.getFirst()[2]) ||
                !history.getFirst()[1].equals(loan[0]) ||
                ((BigDecimal)history.getFirst()[3]).compareTo((BigDecimal)loan[1])!=0 ||
                ((BigDecimal)loan[1]).compareTo((BigDecimal)loan[2])!=0)
            throw conflict("Only an opening with no later loan activity can be cancelled");
        var opening=history.getFirst();
        Account account=account(userId,(Long)opening[1]);
        BigDecimal delta=((BigDecimal)opening[4]).negate();
        balance(account,delta);
        jdbc.sql("UPDATE loans SET outstanding=0 WHERE id=:loan AND user_id=:user")
                .param("loan",loanId).param("user",userId).update();
        jdbc.sql("""
                INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,reverses_event_id,created_at)
                VALUES(:loan,:user,:account,:key,:fingerprint,'REVERSAL',:amount,:delta,:balance,:opening,:created)
                """).param("loan",loanId).param("user",userId).param("account",account.id())
                .param("key",input.requestId().toString()).param("fingerprint",fingerprint)
                .param("amount",opening[3]).param("delta",delta).param("balance",account.balance().add(delta))
                .param("opening",opening[0]).param("created",now()).update();
        return loanId;
    }
    /** Record a present-day cash and principal adjustment; keep opening and subsequent events immutable. */
    @Transactional
    public long correctOpening(long userId,long loanId,CorrectOpening input) {
        if(input==null || input.requestId()==null || input.expectedLastEventId()==null ||
                input.expectedLastEventId()<=0)throw bad("Review the latest loan history before correcting");
        positive(input.expectedPrincipal());positive(input.newPrincipal());
        lockUser(userId);
        String fingerprint=RequestFingerprint.of("CORRECT_OPEN",loanId,input.expectedLastEventId(),input.expectedPrincipal().setScale(2),
                input.newPrincipal().setScale(2));
        var old=replay(userId,input.requestId(),fingerprint);
        if(old!=null){if(old.loanId()!=loanId)throw conflict("Request ID belongs to another loan");return loanId;}
        var loan=jdbc.sql("SELECT opening_account_id,direction,principal,outstanding FROM loans WHERE id=:id AND user_id=:user FOR UPDATE")
                .param("id",loanId).param("user",userId)
                .query((r,n)->new Object[]{r.getLong(1),r.getString(2),r.getBigDecimal(3),r.getBigDecimal(4)})
                .optional().orElseThrow(()->missing("Loan"));
        active(userId,loanId);
        Long lastEvent=jdbc.sql("SELECT MAX(id) FROM loan_events WHERE loan_id=:loan AND user_id=:user")
                .param("loan",loanId).param("user",userId).query(Long.class).single();
        if(!input.expectedLastEventId().equals(lastEvent))throw conflict("Loan history changed; refresh before correcting");
        BigDecimal principal=(BigDecimal)loan[2],newPrincipal=input.newPrincipal();
        if(principal.compareTo(input.expectedPrincipal())!=0)throw conflict("Loan changed; refresh before correcting");
        if(principal.compareTo(newPrincipal)==0)throw bad("Choose a different principal");
        BigDecimal change=newPrincipal.subtract(principal),newOutstanding=((BigDecimal)loan[3]).add(change);
        if(newOutstanding.signum()<0)throw conflict("Correction would make outstanding principal negative");
        // Even a since-reversed repayment was once posted against the old principal. A correction
        // cannot rewrite that historical review, so keep the new principal above its peak.
        BigDecimal running=BigDecimal.ZERO,peak=BigDecimal.ZERO;
        for(var row:jdbc.sql("SELECT kind,amount,reverses_event_id FROM loan_events WHERE loan_id=:loan AND user_id=:user ORDER BY id FOR UPDATE")
                .param("loan",loanId).param("user",userId)
                .query((r,n)->new Object[]{r.getString(1),r.getBigDecimal(2),r.getObject(3,Long.class)}).list()) {
            if("REPAY".equals(row[0])){running=running.add((BigDecimal)row[1]);peak=peak.max(running);}
            else if("REVERSAL".equals(row[0]) && row[2]!=null){
                String targetKind=jdbc.sql("SELECT kind FROM loan_events WHERE id=:id AND loan_id=:loan")
                        .param("id",row[2]).param("loan",loanId).query(String.class).single();
                if("REPAY".equals(targetKind))running=running.subtract((BigDecimal)row[1]);
            }
        }
        if(newPrincipal.compareTo(peak)<0)throw conflict("Correction is below a recorded repayment; retain the original history");
        Account account=account(userId,(Long)loan[0]);
        BigDecimal delta="LENT".equals(loan[1])?change.negate():change;
        balance(account,delta);
        jdbc.sql("UPDATE loans SET principal=:principal,outstanding=:outstanding WHERE id=:id AND user_id=:user")
                .param("principal",newPrincipal).param("outstanding",newOutstanding)
                .param("id",loanId).param("user",userId).update();
        event(userId,loanId,account.id(),input.requestId(),fingerprint,"ADJUST",change.abs(),delta,
                account.balance().add(delta));
        return loanId;
    }
    @Transactional(readOnly=true)
    public List<Loan> loans(long userId) {
        return jdbc.sql("SELECT l.id,l.direction,l.party,l.currency,l.opening_account_id,l.principal,l.outstanding,l.created_at, " +
                        "EXISTS(SELECT 1 FROM loan_events r JOIN loan_events o ON o.id=r.reverses_event_id " +
                        "WHERE r.loan_id=l.id AND r.user_id=l.user_id AND r.kind='REVERSAL' AND o.kind='OPEN') " +
                        "FROM loans l WHERE l.user_id=:user ORDER BY l.id DESC")
                .param("user",userId).query((r,n)->new Loan(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getLong(5),
                        r.getBigDecimal(6),r.getBigDecimal(7),r.getObject(8,LocalDateTime.class).toInstant(ZoneOffset.UTC),r.getBoolean(9))).list();
    }
    @Transactional(readOnly=true)
    public List<LoanEvent> events(long userId,long loanId) {
        if(jdbc.sql("SELECT id FROM loans WHERE id=:id AND user_id=:user").param("id",loanId).param("user",userId)
                .query(Long.class).optional().isEmpty())throw missing("Loan");
        return jdbc.sql("SELECT id,account_id,kind,amount,account_delta,balance_after,reverses_event_id,created_at FROM loan_events WHERE loan_id=:id AND user_id=:user ORDER BY id")
                .param("id",loanId).param("user",userId)
                .query((r,n)->new LoanEvent(r.getLong(1),r.getLong(2),r.getString(3),r.getBigDecimal(4),r.getBigDecimal(5),
                        r.getBigDecimal(6),r.getObject(7,Long.class),r.getObject(8,LocalDateTime.class).toInstant(ZoneOffset.UTC))).list();
    }
    @Transactional
    public long saveGoal(long userId,Long goalId,SaveGoal input) {
        if(input==null || input.accountId()==null)throw bad("Choose an account");
        positive(input.target());String title=name(input.name(),"goal name");lockUser(userId);
        account(userId,input.accountId());
        if(goalId==null) {
            if(jdbc.sql("SELECT id FROM savings_goals WHERE user_id=:user AND account_id=:account")
                    .param("user",userId).param("account",input.accountId()).query(Long.class).optional().isPresent())
                throw conflict("This account already has a goal; edit or restore it");
            jdbc.sql("INSERT INTO savings_goals(user_id,account_id,name,target_amount,created_at) VALUES(:user,:account,:name,:target,:created)")
                    .param("user",userId).param("account",input.accountId()).param("name",title)
                    .param("target",input.target()).param("created",now()).update();
            return insertedId();
        }
        long changed=jdbc.sql("UPDATE savings_goals SET name=:name,target_amount=:target WHERE id=:id AND user_id=:user AND account_id=:account AND archived=0")
                .param("name",title).param("target",input.target()).param("id",goalId)
                .param("user",userId).param("account",input.accountId()).update();
        if(changed==0)throw missing("Active goal");
        return goalId;
    }
    @Transactional
    public void archiveGoal(long userId,long goalId,boolean archived) {
        lockUser(userId);
        long changed=jdbc.sql("UPDATE savings_goals SET archived=:new WHERE id=:id AND user_id=:user AND archived=:old")
                .param("new",archived).param("old",!archived).param("id",goalId).param("user",userId).update();
        if(changed==0)throw conflict("Goal not found or already in this state");
    }
    @Transactional(readOnly=true)
    public List<Goal> goals(long userId) {
        return jdbc.sql("""
                SELECT g.id,g.account_id,a.name,g.name,g.target_amount,a.balance,g.archived
                FROM savings_goals g JOIN accounts a ON a.id=g.account_id AND a.user_id=g.user_id
                WHERE g.user_id=:user ORDER BY g.id DESC
                """).param("user",userId).query((r,n)->{
                    var target=r.getBigDecimal(5);var balance=r.getBigDecimal(6);
                    return new Goal(r.getLong(1),r.getLong(2),r.getString(3),r.getString(4),target,balance,
                            balance.max(BigDecimal.ZERO).min(target),r.getBoolean(7));
                }).list();
    }
}
