package com.pennypilot.service;

import com.pennypilot.dto.CreateTransactionRequest;
import com.pennypilot.entity.*;
import com.pennypilot.repository.*;
import com.pennypilot.util.RequestFingerprint;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RecurringService {
    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private final JdbcClient jdbc;
    private final EntityManager entities;
    private final AccountRepository accounts;
    private final CategoryRepository categories;
    private final TransactionService transactions;

    public RecurringService(JdbcClient jdbc, EntityManager entities, AccountRepository accounts,
                            CategoryRepository categories, TransactionService transactions) {
        this.jdbc=jdbc; this.entities=entities; this.accounts=accounts;
        this.categories=categories; this.transactions=transactions;
    }

    public record Input(@NotNull UUID clientRequestId, @NotBlank @Size(max=100) String title,
                        @NotNull TransactionType type,
                        @NotNull @DecimalMin("0.01") @Digits(integer=17,fraction=2) BigDecimal amount,
                        @Positive Long sourceAccountId, @Positive Long destinationAccountId, @Positive Long categoryId,
                        @NotNull LocalDate firstDate, @NotNull @Pattern(regexp="DAILY|WEEKLY|MONTHLY|YEARLY") String frequency,
                        @Min(0) @Max(7) int reminderDays, boolean autoPost) {}
    public record EditInput(@NotNull @Min(0) Integer expectedRevision,@NotBlank @Size(max=100) String title,
                            @NotNull TransactionType type,
                            @NotNull @DecimalMin("0.01") @Digits(integer=17,fraction=2) BigDecimal amount,
                            @Positive Long sourceAccountId,@Positive Long destinationAccountId,@Positive Long categoryId,
                            @NotNull LocalDate firstDate,@NotNull @Pattern(regexp="DAILY|WEEKLY|MONTHLY|YEARLY") String frequency,
                            @Min(0) @Max(7) int reminderDays,boolean autoPost) {}
    public record Plan(long id, String title, String type, String amount, Long sourceAccountId,
                       Long destinationAccountId, Long categoryId, LocalDate firstDate, LocalDate nextDate,
                       String frequency, int reminderDays, boolean autoPost, boolean paused, String lastError,
                       boolean reminderDue, boolean due,int revision,boolean editable,
                       Long replacesPlanId,Long successorPlanId,boolean canSucceed) {}
    public record Occurrence(LocalDate date, String action, Long transactionId) {}

    private void lock(long user) {
        if(entities.find(User.class,user,LockModeType.PESSIMISTIC_WRITE)==null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
    private Plan map(java.sql.ResultSet r, int index) throws java.sql.SQLException {
        LocalDate next=r.getDate("next_date").toLocalDate();
        boolean paused=r.getBoolean("paused");
        LocalDate today=LocalDate.now(ZONE);
        return new Plan(r.getLong("id"),r.getString("title"),r.getString("type"),
                r.getBigDecimal("amount").setScale(2).toPlainString(),
                r.getObject("source_id",Long.class),r.getObject("destination_id",Long.class),r.getObject("category_id",Long.class),
                r.getDate("first_date").toLocalDate(),next,r.getString("frequency"),r.getInt("reminder_days"),
                r.getBoolean("auto_post"),paused,r.getString("last_error"),
                !paused && !next.minusDays(r.getInt("reminder_days")).isAfter(today),!paused && !next.isAfter(today),
                r.getInt("revision"),paused && !r.getBoolean("has_history"),
                r.getObject("replaces_plan_id",Long.class),r.getObject("successor_id",Long.class),
                paused && r.getBoolean("has_history") && r.getObject("successor_id")==null);
    }
    public List<Plan> list(long user) {
        return jdbc.sql("SELECT p.*,EXISTS(SELECT 1 FROM recurring_occurrences o WHERE o.plan_id=p.id) AS has_history, " +
                        "(SELECT s.id FROM recurring_plans s WHERE s.replaces_plan_id=p.id) AS successor_id " +
                        "FROM recurring_plans p WHERE p.user_id=:user ORDER BY p.next_date,p.id")
                .param("user",user).query(this::map).list();
    }
    private Plan get(long user,long id) {
        return jdbc.sql("SELECT p.*,EXISTS(SELECT 1 FROM recurring_occurrences o WHERE o.plan_id=p.id) AS has_history, " +
                        "(SELECT s.id FROM recurring_plans s WHERE s.replaces_plan_id=p.id) AS successor_id " +
                        "FROM recurring_plans p WHERE p.user_id=:user AND p.id=:id")
                .param("user",user).param("id",id).query(this::map).optional()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
    @Transactional
    public Plan create(long user, Input input) {
        lock(user);
        if(input.firstDate().getYear()<2000 || input.firstDate().getYear()>2100) throw bad("Choose a date between 2000 and 2100.");
        String fingerprint=RequestFingerprint.of(input.title().strip(),input.type(),input.amount().setScale(2),
                input.sourceAccountId(),input.destinationAccountId(),input.categoryId(),input.firstDate(),
                input.frequency(),input.reminderDays(),input.autoPost());
        var existing=jdbc.sql("SELECT id,fingerprint FROM recurring_plans WHERE user_id=:user AND client_id=:client")
                .param("user",user).param("client",input.clientRequestId().toString())
                .query((r,n)->Map.entry(r.getLong(1),r.getString(2))).optional();
        if(existing.isPresent()) {
            if(!existing.get().getValue().equals(fingerprint)) throw conflict("This request already has saved details.");
            return get(user,existing.get().getKey());
        }
        validateLinks(user,input.type(),input.sourceAccountId(),input.destinationAccountId(),input.categoryId());
        jdbc.sql("""
            INSERT INTO recurring_plans(user_id,client_id,fingerprint,title,type,amount,source_id,destination_id,
              category_id,first_date,next_date,frequency,reminder_days,auto_post)
            VALUES(:user,:client,:fingerprint,:title,:type,:amount,:source,:destination,:category,:first,:first,:frequency,:days,:auto)
            """).param("user",user).param("client",input.clientRequestId().toString()).param("fingerprint",fingerprint)
                .param("title",input.title().strip()).param("type",input.type().name()).param("amount",input.amount())
                .param("source",input.sourceAccountId()).param("destination",input.destinationAccountId())
                .param("category",input.categoryId()).param("first",input.firstDate()).param("frequency",input.frequency())
                .param("days",input.reminderDays()).param("auto",input.autoPost()).update();
        long id=jdbc.sql("SELECT id FROM recurring_plans WHERE user_id=:user AND client_id=:client")
                .param("user",user).param("client",input.clientRequestId().toString()).query(Long.class).single();
        return get(user,id);
    }
    private void validateLinks(long user,TransactionType type,Long source,Long destination,Long categoryId) {
        if(type==TransactionType.INCOME) {
            if(source!=null || destination==null) throw bad("Choose an income destination.");
        } else if(type==TransactionType.EXPENSE) {
            if(source==null || destination!=null) throw bad("Choose an expense account.");
        } else if(source==null || destination==null || source.equals(destination)) throw bad("Choose two distinct transfer accounts.");
        String currency=entities.find(User.class,user).getLedgerCurrency();
        for(Long id:Arrays.asList(source,destination)) {
            if(id==null) continue;
            var account=accounts.findByIdAndUser_Id(id,user).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
            if(account.isArchived() || account.getType()==AccountType.CREDIT_CARD || !currency.equals(account.getCurrency()))
                throw conflict("Choose an active account in your ledger currency.");
        }
        if(categoryId!=null) {
            var category=categories.findByIdAndUser_Id(categoryId,user)
                    .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
            if(category.isArchived() || category.getType()!=type || type==TransactionType.TRANSFER)
                throw bad("Choose an active category matching this transaction.");
        }
    }
    @Transactional
    public Plan edit(long user,long id,EditInput input) {
        lock(user);
        Plan old=get(user,id);
        if(!old.paused() || !old.editable())throw conflict("Pause a plan before editing; plans with recorded or skipped occurrences cannot be changed.");
        if(input.expectedRevision()==null || old.revision()!=input.expectedRevision())
            throw conflict("Plan changed; refresh before editing.");
        if(input.firstDate().isBefore(LocalDate.now(ZONE)) || input.firstDate().getYear()>2100)
            throw bad("Choose today or a future first due date no later than 2100.");
        validateLinks(user,input.type(),input.sourceAccountId(),input.destinationAccountId(),input.categoryId());
        int changed=jdbc.sql("""
                UPDATE recurring_plans SET title=:title,type=:type,amount=:amount,source_id=:source,
                    destination_id=:destination,category_id=:category,first_date=:first,next_date=:first,
                    frequency=:frequency,reminder_days=:days,auto_post=:auto,last_error=NULL,revision=revision+1
                WHERE user_id=:user AND id=:id AND revision=:revision AND paused=TRUE
                """).param("title",input.title().strip()).param("type",input.type().name())
                .param("amount",input.amount()).param("source",input.sourceAccountId())
                .param("destination",input.destinationAccountId()).param("category",input.categoryId())
                .param("first",input.firstDate()).param("frequency",input.frequency())
                .param("days",input.reminderDays()).param("auto",input.autoPost())
                .param("user",user).param("id",id).param("revision",input.expectedRevision()).update();
        if(changed!=1)throw conflict("Plan changed; refresh before editing.");
        return get(user,id);
    }
    @Transactional
    public Plan succeed(long user,long id,int expectedRevision,Input input) {
        lock(user);
        Plan old=get(user,id);
        String fingerprint=RequestFingerprint.of(input.title().strip(),input.type(),input.amount().setScale(2),
                input.sourceAccountId(),input.destinationAccountId(),input.categoryId(),input.firstDate(),
                input.frequency(),input.reminderDays(),input.autoPost());
        var replay=jdbc.sql("SELECT id,fingerprint,replaces_plan_id FROM recurring_plans WHERE user_id=:user AND client_id=:client")
                .param("user",user).param("client",input.clientRequestId().toString())
                .query((r,n)->new Object[]{r.getLong(1),r.getString(2),r.getObject(3,Long.class)}).optional();
        if(replay.isPresent()) {
            Object[] saved=replay.get();
            if(!fingerprint.equals(saved[1]) || !Objects.equals(id,saved[2]))throw conflict("This request already has saved details.");
            return get(user,(long)saved[0]);
        }
        if(expectedRevision!=old.revision())throw conflict("Plan changed; refresh before replacing it.");
        if(!old.canSucceed())throw conflict("Pause a plan with history before replacing it; each plan can have one successor.");
        if(input.firstDate().isBefore(LocalDate.now(ZONE)) || input.firstDate().isBefore(old.nextDate()))
            throw bad("The new first due date must be today or later, and no earlier than the old plan's next due date.");
        Plan created=create(user,input);
        jdbc.sql("UPDATE recurring_plans SET paused=TRUE,replaces_plan_id=:old WHERE user_id=:user AND id=:id")
                .param("old",id).param("user",user).param("id",created.id()).update();
        jdbc.sql("UPDATE recurring_plans SET revision=revision+1 WHERE user_id=:user AND id=:old")
                .param("user",user).param("old",id).update();
        return get(user,created.id());
    }
    @Transactional
    public Plan pause(long user,long id,boolean paused) {
        lock(user);Plan plan=get(user,id);
        if(!paused && plan.successorPlanId()!=null)throw conflict("This plan has been replaced and cannot resume.");
        jdbc.sql("UPDATE recurring_plans SET paused=:paused WHERE user_id=:user AND id=:id")
                .param("paused",paused).param("user",user).param("id",id).update();
        return get(user,id);
    }
    public List<Occurrence> history(long user,long id) {
        get(user,id);
        return jdbc.sql("SELECT due_date,action,transaction_id FROM recurring_occurrences WHERE plan_id=:id ORDER BY due_date DESC LIMIT 50")
                .param("id",id).query((r,n)->new Occurrence(r.getDate(1).toLocalDate(),r.getString(2),r.getObject(3,Long.class))).list();
    }
    public static LocalDate nextDate(LocalDate anchor,LocalDate due,String frequency) {
        return switch(frequency) {
            case "DAILY" -> due.plusDays(1);
            case "WEEKLY" -> due.plusWeeks(1);
            case "MONTHLY" -> {var month=YearMonth.from(due).plusMonths(1);yield month.atDay(Math.min(anchor.getDayOfMonth(),month.lengthOfMonth()));}
            case "YEARLY" -> {var month=YearMonth.of(due.getYear()+1,anchor.getMonth());yield month.atDay(Math.min(anchor.getDayOfMonth(),month.lengthOfMonth()));}
            default -> throw bad("Unknown frequency.");
        };
    }
    @Transactional
    public Occurrence act(long user,long id,LocalDate date,String action) {
        lock(user);
        Plan plan=get(user,id);
        var previous=jdbc.sql("SELECT action,transaction_id FROM recurring_occurrences WHERE plan_id=:id AND due_date=:date")
                .param("id",id).param("date",date)
                .query((r,n)->new Occurrence(date,r.getString(1),r.getObject(2,Long.class))).optional();
        if(previous.isPresent()) {
            if(!previous.get().action().equals(action)) throw conflict("This occurrence already has a different outcome.");
            return previous.get();
        }
        if(plan.paused() || !date.equals(plan.nextDate()) || date.isAfter(LocalDate.now(ZONE)))
            throw conflict("Refresh the plan and review its next due date.");
        Long transactionId=null;
        if("RECORD".equals(action)) {
            var transaction=new CreateTransactionRequest();
            transaction.setClientRequestId(UUID.nameUUIDFromBytes(("recurring:"+user+":"+id+":"+date).getBytes(StandardCharsets.UTF_8)));
            transaction.setType(TransactionType.valueOf(plan.type()));
            transaction.setAmount(new BigDecimal(plan.amount()));transaction.setDescription(plan.title());
            transaction.setSourceAccountId(plan.sourceAccountId());transaction.setDestinationAccountId(plan.destinationAccountId());
            transaction.setCategoryId(plan.categoryId());transaction.setOccurredAt(date.atStartOfDay(ZONE).toInstant());
            transactionId=transactions.createTransaction(user,transaction);
        } else if(!"SKIP".equals(action)) throw bad("Choose RECORD or SKIP.");
        jdbc.sql("INSERT INTO recurring_occurrences(plan_id,due_date,action,transaction_id) VALUES(:id,:date,:action,:transaction)")
                .param("id",id).param("date",date).param("action",action).param("transaction",transactionId).update();
        jdbc.sql("UPDATE recurring_plans SET next_date=:next,last_error=NULL WHERE id=:id")
                .param("next",nextDate(plan.firstDate(),date,plan.frequency())).param("id",id).update();
        return new Occurrence(date,action,transactionId);
    }
    public record Due(long user,long id,LocalDate date) {}
    public List<Due> automaticDue() {
        return jdbc.sql("SELECT user_id,id,next_date FROM recurring_plans WHERE auto_post=TRUE AND paused=FALSE AND next_date<=:today ORDER BY next_date,id LIMIT 50")
                .param("today",LocalDate.now(ZONE)).query((r,n)->new Due(r.getLong(1),r.getLong(2),r.getDate(3).toLocalDate())).list();
    }
    public void failed(Due due) {
        jdbc.sql("UPDATE recurring_plans SET last_error=:error WHERE user_id=:user AND id=:id AND next_date=:date")
                .param("error","Could not record this occurrence. Check the account, category and available balance.")
                .param("user",due.user()).param("id",due.id()).param("date",due.date()).update();
    }
    private static ResponseStatusException bad(String reason) {return new ResponseStatusException(HttpStatus.BAD_REQUEST,reason);}
    private static ResponseStatusException conflict(String reason) {return new ResponseStatusException(HttpStatus.CONFLICT,reason);}
}
