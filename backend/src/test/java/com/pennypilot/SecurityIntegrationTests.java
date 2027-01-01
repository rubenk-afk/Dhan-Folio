package com.pennypilot;

import com.pennypilot.entity.*;
import com.pennypilot.repository.*;
import com.pennypilot.security.JwtService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import static org.junit.jupiter.api.Assertions.*;

@TestPropertySource(properties = "app.fixtures.unverified-registration=true")
class SecurityIntegrationTests extends MySqlIntegrationTest {
    @Value("${local.server.port}") int port;
    @Autowired UserRepository users;
    @Autowired AccountRepository accounts;
    @Autowired JwtService jwt;
    @Autowired com.pennypilot.service.GoogleIdentityService google;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcClient jdbc;
    @Autowired com.pennypilot.service.EncryptedBackupService encryptedBackups;
    static final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    static final JsonMapper json=JsonMapper.builder().build();
    User owner,other; String token,otherToken;Long account;
    @BeforeEach void setup() {
        owner=users.save(new User("Owner",UUID.randomUUID()+"@example.invalid",encoder.encode("Test-only-Password1!")));
        other=users.save(new User("Other",UUID.randomUUID()+"@example.invalid",encoder.encode("Test-only-Password1!")));
        token=jwt.generateToken(owner.getId());otherToken=jwt.generateToken(other.getId());
        Account a=new Account();a.setUser(owner);a.setName("Owner bank");a.setType(AccountType.BANK);a.setBalance(new java.math.BigDecimal("100"));account=accounts.save(a).getId();
    }
    HttpResponse<String> call(String method,String path,String auth,String body) throws Exception {
        var b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(10));
        if(auth!=null)b.header("Authorization",auth);
        if(body!=null)b.header("Content-Type","application/json");
        return client.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
    }
    String bearer(String value){return "Bearer "+value;}
    JsonNode body(HttpResponse<String> r){return json.readTree(r.body());}
    @ParameterizedTest @ValueSource(strings={"/api/accounts","/api/transactions","/api/groups","/api/friends","/api/categories","/api/upi/captures","/api/auth/me"})
    void protectedEndpointsRejectAnonymousRequests(String path) throws Exception {assertEquals(401,call("GET",path,null,null).statusCode());}
    @Test void malformedAndTamperedTokensRejected() throws Exception {
        assertEquals(401,call("GET","/api/auth/me","Bearer not-a-token",null).statusCode());
        String[] parts=token.split("\\.");parts[1]=Base64.getUrlEncoder().withoutPadding().encodeToString("{\"sub\":\"1\",\"exp\":9999999999}".getBytes());
        assertEquals(401,call("GET","/api/auth/me",bearer(String.join(".",parts)),null).statusCode());
    }
    @Test void expiredTokenRejected() throws Exception {
        var key=Keys.hmacShaKeyFor(Base64.getDecoder().decode("dGVzdC1vbmx5LW5vdC1hLWRlcGxveW1lbnQtc2VjcmV0LTAwMDE="));
        String expired=Jwts.builder().subject(owner.getId().toString()).expiration(new Date(System.currentTimeMillis()-60000)).signWith(key).compact();
        assertEquals(401,call("GET","/api/auth/me",bearer(expired),null).statusCode());
    }
    @Test void deletedUserTokenRejected() throws Exception {
        User removed=users.save(new User("Deleted",UUID.randomUUID()+"@example.invalid","unused"));String t=jwt.generateToken(removed.getId());users.delete(removed);
        assertEquals(401,call("GET","/api/auth/me",bearer(t),null).statusCode());
    }
    @Test void loginReturnsUsableTokenAndNoPasswordHash() throws Exception {
        var login=call("POST","/api/auth/login",null,json.writeValueAsString(Map.of("email",owner.getEmail(),"password","Test-only-Password1!")));
        assertEquals(200,login.statusCode());assertFalse(login.body().contains("password"));
        var me=call("GET","/api/auth/me",bearer(body(login).get("accessToken").asText()),null);assertEquals(200,me.statusCode());assertEquals(owner.getId(),body(me).get("id").asLong());
    }
    @Test void wrongPasswordRejectedAndBasicAuthenticationDisabled() throws Exception {
        assertEquals(401,call("POST","/api/auth/login",null,json.writeValueAsString(Map.of("email",owner.getEmail(),"password","incorrect"))).statusCode());
        String basic=Base64.getEncoder().encodeToString((owner.getEmail()+":Test-only-Password1!").getBytes());
        assertEquals(401,call("GET","/api/accounts","Basic "+basic,null).statusCode());
    }
    static String authenticatorCode(String secret) throws Exception {
        String alphabet="ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";byte[] decoded=new byte[20];int buffer=0,bits=0,index=0;
        for(char ch:secret.toCharArray()){buffer=(buffer<<5)|alphabet.indexOf(ch);bits+=5;
            if(bits>=8){decoded[index++]=(byte)(buffer>>(bits-8));bits-=8;}}
        Mac mac=Mac.getInstance("HmacSHA1");mac.init(new SecretKeySpec(decoded,"HmacSHA1"));
        byte[] hash=mac.doFinal(ByteBuffer.allocate(8).putLong(System.currentTimeMillis()/30000).array());int offset=hash[19]&15;
        int number=(((hash[offset]&127)<<24)|((hash[offset+1]&255)<<16)|((hash[offset+2]&255)<<8)|(hash[offset+3]&255))%1_000_000;
        return String.format("%06d",number);
    }
    @Test void authenticatorEnrollmentReplayRecoveryAndIsolation() throws Exception {
        String password="{\"password\":\"Test-only-Password1!\"}";
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),password).statusCode());
        assertEquals(403,call("POST","/api/security/totp/start",bearer(otherToken),"{}").statusCode());
        var started=call("POST","/api/security/totp/start",bearer(token),"{}");assertEquals(200,started.statusCode());
        String secret=body(started).get("secret").asText(),code=authenticatorCode(secret);
        byte[] encrypted=jdbc.sql("SELECT pending_cipher FROM user_authenticators WHERE user_id=:id")
                .param("id",owner.getId()).query(byte[].class).single();
        assertFalse(new String(encrypted).contains(secret));
        var confirmed=call("POST","/api/security/totp/confirm",bearer(token),"{\"code\":\""+code+"\"}");
        assertEquals(200,confirmed.statusCode());assertEquals(8,body(confirmed).get("recoveryCodes").size());
        assertEquals(403,call("POST","/api/security/totp/verify",bearer(token),"{\"code\":\""+code+"\"}").statusCode());
        assertEquals(403,call("DELETE","/api/security/totp",bearer(token),null).statusCode());
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),password).statusCode());
        assertEquals(403,call("DELETE","/api/security/totp",bearer(token),null).statusCode());
        String recovery=body(confirmed).get("recoveryCodes").get(0).asText();
        assertEquals(403,call("POST","/api/security/totp/verify",bearer(otherToken),"{\"code\":\""+recovery+"\"}").statusCode());
        assertEquals(200,call("POST","/api/security/totp/verify",bearer(token),"{\"code\":\""+recovery+"\"}").statusCode());
        assertEquals(403,call("POST","/api/security/totp/verify",bearer(token),"{\"code\":\""+recovery+"\"}").statusCode());
        assertEquals(204,call("DELETE","/api/security/totp",bearer(token),null).statusCode());
        assertFalse(body(call("GET","/api/security/totp",bearer(token),null)).get("enabled").asBoolean());
        assertTrue(body(call("GET","/api/security/events",bearer(token),null)).size()>0);
        assertEquals(0,body(call("GET","/api/security/events",bearer(otherToken),null)).size());
    }
    @Test void authenticatorTemporarilyBlocksAfterFiveWrongCodes() throws Exception {
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),"{\"password\":\"Test-only-Password1!\"}").statusCode());
        String secret=body(call("POST","/api/security/totp/start",bearer(token),"{}")).get("secret").asText();
        var confirmed=call("POST","/api/security/totp/confirm",bearer(token),"{\"code\":\""+authenticatorCode(secret)+"\"}");
        assertEquals(200,confirmed.statusCode());String recovery=body(confirmed).get("recoveryCodes").get(0).asText();
        for(int i=0;i<5;i++)assertEquals(403,call("POST","/api/security/totp/verify",bearer(token),"{\"code\":\"00000000\"}").statusCode());
        assertEquals(403,call("POST","/api/security/totp/verify",bearer(token),"{\"code\":\""+recovery+"\"}").statusCode());
    }
    @Test void enrolledLoginRequiresOneTimeMfaBeforeAnySession() throws Exception {
        String oldOtherDevice=jwt.generateToken(owner.getId());
        String password="{\"password\":\"Test-only-Password1!\"}";
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),password).statusCode());
        String secret=body(call("POST","/api/security/totp/start",bearer(token),"{}")).get("secret").asText();
        var enrolled=call("POST","/api/security/totp/confirm",bearer(token),"{\"code\":\""+authenticatorCode(secret)+"\"}");
        assertEquals(200,enrolled.statusCode());
        assertEquals(401,call("GET","/api/auth/me",bearer(oldOtherDevice),null).statusCode());
        String recovery=body(enrolled).get("recoveryCodes").get(0).asText();
        String login=json.writeValueAsString(Map.of("email",owner.getEmail(),"password","Test-only-Password1!"));
        var challenge=call("POST","/api/auth/login",null,login);
        assertEquals(200,challenge.statusCode());assertFalse(challenge.body().contains("accessToken"));
        String mfaToken=body(challenge).get("mfaToken").asText();
        assertEquals(401,call("GET","/api/auth/me",bearer(mfaToken),null).statusCode());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->jwt.generateToken(owner.getId()));
        assertEquals(403,call("POST","/api/auth/mfa",null,"{\"mfaToken\":\""+mfaToken+"\",\"code\":\"00000000\"}").statusCode());
        var completed=call("POST","/api/auth/mfa",null,"{\"mfaToken\":\""+mfaToken+"\",\"code\":\""+recovery+"\"}");
        assertEquals(200,completed.statusCode());String access=body(completed).get("accessToken").asText();
        assertEquals(200,call("GET","/api/auth/me",bearer(access),null).statusCode());
        assertEquals(403,call("POST","/api/auth/mfa",null,"{\"mfaToken\":\""+mfaToken+"\",\"code\":\""+recovery+"\"}").statusCode());
        assertEquals(200,call("POST","/api/auth/login",null,json.writeValueAsString(Map.of("email",other.getEmail(),"password","Test-only-Password1!"))).statusCode());
    }
    @Test void privacyExportRequiresRecentProofAndContainsOnlyOwnedFinancialData() throws Exception {
        assertEquals(403,call("GET","/api/privacy/export",bearer(token),null).statusCode());
        assertEquals(403,call("GET","/api/privacy/export",bearer(otherToken),null).statusCode());
        Account outsider=new Account();outsider.setUser(other);outsider.setName("Other private bank");
        outsider.setType(AccountType.BANK);outsider.setBalance(new java.math.BigDecimal("50"));accounts.save(outsider);
        var expense=call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","EXPENSE","amount","12.50","sourceAccountId",account,"description","Owner purchase")));
        assertEquals(201,expense.statusCode());long transaction=body(expense).get("id").asLong();
        assertEquals(201,call("POST","/api/transactions/"+transaction+"/refunds",bearer(token),
                "{\"amount\":\"2.50\",\"reason\":\"Partial return\"}").statusCode());
        jdbc.sql("INSERT INTO receipt_attachments(transaction_id,media_type,image) VALUES(:id,'image/jpeg',:image)")
                .param("id",transaction).param("image","fictional receipt".getBytes(java.nio.charset.StandardCharsets.UTF_8)).update();
        jdbc.sql("INSERT INTO categories(archived,name,type,user_id) VALUES(0,'Groceries','EXPENSE',:user)")
                .param("user",owner.getId()).update();
        long category=jdbc.sql("SELECT id FROM categories WHERE user_id=:user AND name='Groceries'")
                .param("user",owner.getId()).query(Long.class).single();
        jdbc.sql("INSERT INTO budgets(limit_amount,budget_month,budget_year,category_id,user_id) VALUES(100,12,2026,:category,:user)")
                .param("category",category).param("user",owner.getId()).update();
        jdbc.sql("INSERT INTO account_reconciliations(account_id,request_id,before_balance,after_balance,note,created_at) VALUES(:account,:key,100,90,'Demo count',UTC_TIMESTAMP(6))")
                .param("account",account).param("key",UUID.randomUUID().toString()).update();
        jdbc.sql("INSERT INTO loans(user_id,opening_account_id,direction,party,principal,outstanding,currency,created_at) VALUES(:user,:account,'LENT','Demo friend',5,5,'INR',UTC_TIMESTAMP(6))")
                .param("user",owner.getId()).param("account",account).update();
        jdbc.sql("INSERT INTO savings_goals(user_id,account_id,name,target_amount,created_at) VALUES(:user,:account,'Demo goal',200,UTC_TIMESTAMP(6))")
                .param("user",owner.getId()).param("account",account).update();
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        var exported=call("GET","/api/privacy/export",bearer(token),null);
        assertEquals(200,exported.statusCode());assertTrue(exported.headers().firstValue("Content-Disposition").orElse("").contains("attachment"));
        assertEquals("no-store",exported.headers().firstValue("Cache-Control").orElse(""));
        var data=body(exported);assertEquals(16,data.get("version").asInt());
        assertEquals(owner.getEmail(),data.get("profile").get("email").asText());
        assertEquals(1,data.get("accounts").size());assertEquals(1,data.get("transactions").size());
        assertEquals(1,data.get("refunds").size());assertEquals(1,data.get("budgets").size());
        assertEquals(1,data.get("reconciliations").size());assertEquals(1,data.get("loans").size());
        assertEquals(1,data.get("savingsGoals").size());assertEquals(1,data.get("receipts").size());
        assertEquals(java.util.Base64.getEncoder().encodeToString("fictional receipt".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                data.get("receipts").get(0).get("image").asText());
        assertFalse(exported.body().contains(other.getEmail()));assertFalse(exported.body().contains("Other private bank"));
        assertFalse(exported.body().contains(owner.getPasswordHash()));
        for(String forbidden:List.of("password_hash","secret_cipher","recovery_codes","refresh_hash","request_fingerprint"))
            assertFalse(exported.body().contains(forbidden));
        assertEquals(200,call("POST","/api/security/reauth",bearer(otherToken),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        var otherExport=body(call("GET","/api/privacy/export",bearer(otherToken),null));
        assertEquals(1,otherExport.get("accounts").size());
        assertFalse(otherExport.toString().contains("Owner purchase"));
    }
    @Test void encryptedBackupPreviewRejectsWrongPasswordTamperingAndCrossAccount() throws Exception {
        String passphrase="fictional backup phrase 123";
        assertEquals(403,call("POST","/api/privacy/backup",bearer(token),
                json.writeValueAsString(Map.of("passphrase",passphrase))).statusCode());
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        var backup=call("POST","/api/privacy/backup",bearer(token),
                json.writeValueAsString(Map.of("passphrase",passphrase)));
        assertEquals(200,backup.statusCode());assertEquals("no-store",backup.headers().firstValue("Cache-Control").orElse(""));
        assertFalse(backup.body().contains(owner.getEmail()));
        assertFalse(backup.body().contains(owner.getPasswordHash()));
        var envelope=body(backup);
        assertEquals("dhan-folio-encrypted-backup",envelope.get("format").asText());
        assertEquals(1,envelope.get("version").asInt());
        assertEquals(400,call("POST","/api/privacy/backup/preview",bearer(token),
                json.writeValueAsString(Map.of("passphrase","wrong fictional phrase","backup",envelope))).statusCode());
        String ciphertext=envelope.get("ciphertext").asText();
        String changed=(ciphertext.charAt(0)=='A'?'B':'A')+ciphertext.substring(1);
        var tampered=json.readTree(backup.body().replace(ciphertext,changed));
        assertEquals(400,call("POST","/api/privacy/backup/preview",bearer(token),
                json.writeValueAsString(Map.of("passphrase",passphrase,"backup",tampered))).statusCode());
        var preview=call("POST","/api/privacy/backup/preview",bearer(token),
                json.writeValueAsString(Map.of("passphrase",passphrase,"backup",envelope)));
        assertEquals(200,preview.statusCode());assertFalse(body(preview).get("restoreAvailable").asBoolean());
        assertEquals(1,body(preview).get("counts").get("accounts").asInt());
        assertEquals(200,call("POST","/api/security/reauth",bearer(otherToken),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        assertEquals(409,call("POST","/api/privacy/backup/preview",bearer(otherToken),
                json.writeValueAsString(Map.of("passphrase",passphrase,"backup",envelope))).statusCode());
        var oversized=new com.pennypilot.service.EncryptedBackupService.Envelope(
                "dhan-folio-encrypted-backup",1,"PBKDF2-HMAC-SHA256",310000,"AA==","AA==","A".repeat(27_000_001));
        assertEquals(400,assertThrows(org.springframework.web.server.ResponseStatusException.class,
                ()->encryptedBackups.preview(owner.getId(),passphrase,oversized)).getStatusCode().value());
        assertEquals(0,new java.math.BigDecimal("100").compareTo(accounts.findById(account).orElseThrow().getBalance()));
    }
    @Test void encryptedLinkedLedgerRestoresOnlyAfterPreviewIntoEmptyFixtureAndReplayIsSafe() throws Exception {
        String passphrase="fictional restore phrase 123";
        jdbc.sql("UPDATE accounts SET opening_balance=100,created_at=UTC_TIMESTAMP(6) WHERE id=:id")
                .param("id",account).update();
        jdbc.sql("INSERT INTO categories(archived,name,type,user_id) VALUES(0,'Fictional groceries','EXPENSE',:user)")
                .param("user",owner.getId()).update();
        long category=jdbc.sql("SELECT id FROM categories WHERE user_id=:user AND name='Fictional groceries'")
                .param("user",owner.getId()).query(Long.class).single();
        var expense=call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","EXPENSE","amount","12.50","sourceAccountId",account,"categoryId",category,"description","Fictional purchase")));
        assertEquals(201,expense.statusCode());long original=body(expense).get("id").asLong();
        String statementDate=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        String statementHash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest((statementDate+"|DEBIT|12.50|fictional purchase").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(201,call("POST","/api/transactions/"+original+"/refunds",bearer(token),
                "{\"amount\":\"2.50\",\"reason\":\"Fictional return\"}").statusCode());
        jdbc.sql("INSERT INTO budgets(limit_amount,budget_month,budget_year,category_id,user_id) VALUES(50,12,2026,:category,:user)")
                .param("category",category).param("user",owner.getId()).update();
        jdbc.sql("INSERT INTO loans(user_id,opening_account_id,direction,party,principal,outstanding,currency,created_at) VALUES(:user,:account,'LENT','Fictional friend',10,6,'INR',UTC_TIMESTAMP(6))")
                .param("user",owner.getId()).param("account",account).update();
        long originalLoan=jdbc.sql("SELECT id FROM loans WHERE user_id=:user").param("user",owner.getId()).query(Long.class).single();
        jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,created_at) VALUES(:loan,:user,:account,:key,:fingerprint,'OPEN',10,-10,80,UTC_TIMESTAMP(6))")
                .param("loan",originalLoan).param("user",owner.getId()).param("account",account)
                .param("key",UUID.randomUUID().toString()).param("fingerprint","a".repeat(64)).update();
        jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,created_at) VALUES(:loan,:user,:account,:key,:fingerprint,'REPAY',4,4,84,UTC_TIMESTAMP(6))")
                .param("loan",originalLoan).param("user",owner.getId()).param("account",account)
                .param("key",UUID.randomUUID().toString()).param("fingerprint","b".repeat(64)).update();
        jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,created_at) VALUES(:loan,:user,:account,:key,:fingerprint,'INTEREST',2,2,86,UTC_TIMESTAMP(6))")
                .param("loan",originalLoan).param("user",owner.getId()).param("account",account)
                .param("key",UUID.randomUUID().toString()).param("fingerprint","f".repeat(64)).update();
        long originalInterest=jdbc.sql("SELECT id FROM loan_events WHERE loan_id=:loan AND kind='INTEREST' ORDER BY id LIMIT 1")
                .param("loan",originalLoan).query(Long.class).single();
        jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,created_at) VALUES(:loan,:user,:account,:key,:fingerprint,'INTEREST',1,1,87,UTC_TIMESTAMP(6))")
                .param("loan",originalLoan).param("user",owner.getId()).param("account",account)
                .param("key",UUID.randomUUID().toString()).param("fingerprint","h".repeat(64)).update();
        jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,reverses_event_id,created_at) VALUES(:loan,:user,:account,:key,:fingerprint,'REVERSAL',2,-2,85,:target,UTC_TIMESTAMP(6))")
                .param("loan",originalLoan).param("user",owner.getId()).param("account",account)
                .param("key",UUID.randomUUID().toString()).param("fingerprint","g".repeat(64)).param("target",originalInterest).update();
        jdbc.sql("INSERT INTO account_reconciliations(account_id,request_id,before_balance,after_balance,note,created_at) VALUES(:account,:key,85,83,'Fictional count',UTC_TIMESTAMP(6))")
                .param("account",account).param("key",UUID.randomUUID().toString()).update();
        jdbc.sql("INSERT INTO savings_goals(user_id,account_id,name,target_amount,archived,created_at) VALUES(:user,:account,'Fictional recovery drill goal',200,0,UTC_TIMESTAMP(6))")
                .param("user",owner.getId()).param("account",account).update();
        jdbc.sql("INSERT INTO accounts(user_id,name,type,balance,opening_balance,currency,archived,created_at) VALUES(:user,'Fictional USD bank','BANK',60,50,'USD',0,UTC_TIMESTAMP(6))")
                .param("user",owner.getId()).update();
        long foreignAccount=jdbc.sql("SELECT id FROM accounts WHERE user_id=:user AND currency='USD'")
                .param("user",owner.getId()).query(Long.class).single();
        jdbc.sql("INSERT INTO fx_valuation_rates(user_id,currency,ledger_currency,ledger_per_unit,rate_date,request_id,fingerprint,created_at) VALUES(:user,'USD','INR',83.123456789012,CURDATE(),:key,:fingerprint,UTC_TIMESTAMP(6))")
                .param("user",owner.getId()).param("key",UUID.randomUUID().toString()).param("fingerprint","v".repeat(64)).update();
        jdbc.sql("INSERT INTO fx_transfers(user_id,source_account_id,destination_account_id,request_id,fingerprint,source_currency,destination_currency,source_amount,destination_amount,rate,source_fee,rate_source,created_at) VALUES(:user,:source,:destination,:key,:fingerprint,'INR','USD',20,10,0.5,1,'MANUAL',UTC_TIMESTAMP(6))")
                .param("user",owner.getId()).param("source",account).param("destination",foreignAccount)
                .param("key",UUID.randomUUID().toString()).param("fingerprint","d".repeat(64)).update();
        jdbc.sql("INSERT INTO recurring_plans(user_id,client_id,fingerprint,title,type,amount,source_id,first_date,next_date,frequency,reminder_days,auto_post,paused) VALUES(:user,:key,:fingerprint,'Fictional reminder','EXPENSE',5,:account,CURDATE(),DATE_ADD(CURDATE(),INTERVAL 1 DAY),'DAILY',1,0,1)")
                .param("user",owner.getId()).param("key",UUID.randomUUID().toString())
                .param("fingerprint","e".repeat(64)).param("account",account).update();
        long originalPlan=jdbc.sql("SELECT id FROM recurring_plans WHERE user_id=:user")
                .param("user",owner.getId()).query(Long.class).single();
        jdbc.sql("INSERT INTO recurring_occurrences(plan_id,due_date,action) VALUES(:plan,CURDATE(),'SKIP')")
                .param("plan",originalPlan).update();
        jdbc.sql("INSERT INTO recurring_plans(user_id,client_id,fingerprint,title,type,amount,source_id,first_date,next_date,frequency,reminder_days,auto_post,paused,replaces_plan_id) VALUES(:user,:key,:fingerprint,'Fictional successor','EXPENSE',6,:account,DATE_ADD(CURDATE(),INTERVAL 1 DAY),DATE_ADD(CURDATE(),INTERVAL 1 DAY),'DAILY',1,0,1,:old)")
                .param("user",owner.getId()).param("key",UUID.randomUUID().toString())
                .param("fingerprint","z".repeat(64)).param("account",account).param("old",originalPlan).update();
        var receiptPng=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",receiptPng);
        jdbc.sql("INSERT INTO receipt_attachments(transaction_id,media_type,image) VALUES(:transaction,'image/png',:image)")
                .param("transaction",original).param("image",receiptPng.toByteArray()).update();
        jdbc.sql("INSERT INTO statement_posted_rows(user_id,account_id,row_hash,transaction_id,created_at) VALUES(:user,:account,:hash,:transaction,UTC_TIMESTAMP(6))")
                .param("user",owner.getId()).param("account",account).param("hash",statementHash)
                .param("transaction",original).update();
        jdbc.sql("UPDATE accounts SET balance=62 WHERE id=:account").param("account",account).update();
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        JsonNode backup=body(call("POST","/api/privacy/backup",bearer(token),
                json.writeValueAsString(Map.of("passphrase",passphrase))));
        String previewInput=json.writeValueAsString(Map.of("passphrase",passphrase,"backup",backup));
        var occupied=body(call("POST","/api/privacy/backup/preview",bearer(token),previewInput));
        assertFalse(occupied.get("restoreAvailable").asBoolean());
        assertEquals(403,call("POST","/api/privacy/backup/preview",bearer(otherToken),previewInput).statusCode());
        // This test uses a disposable account. Clear only its fixture rows to model a fresh empty ledger.
        jdbc.sql("DELETE FROM refunds WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM budgets WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM account_reconciliations WHERE account_id=:account").param("account",account).update();
        jdbc.sql("DELETE FROM savings_goals WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM loan_events WHERE user_id=:user AND kind='REVERSAL'").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM loan_events WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM loans WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM recurring_occurrences WHERE plan_id=:plan").param("plan",originalPlan).update();
        jdbc.sql("UPDATE recurring_plans SET replaces_plan_id=NULL WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM recurring_plans WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM fx_transfers WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM fx_valuation_rates WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM statement_posted_rows WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM receipt_attachments WHERE transaction_id=:transaction").param("transaction",original).update();
        jdbc.sql("DELETE FROM transactions WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM categories WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM accounts WHERE user_id=:user").param("user",owner.getId()).update();
        var preview=call("POST","/api/privacy/backup/preview",bearer(token),previewInput);
        assertEquals(200,preview.statusCode(),preview.body());
        JsonNode reviewed=body(preview);assertTrue(reviewed.get("restoreAvailable").asBoolean(),preview.body());
        String restoreToken=reviewed.get("restoreToken").asText();
        var input=Map.of("passphrase",passphrase,"backup",backup,"restoreToken",restoreToken,
                "confirmation","RESTORE MY EMPTY LEDGER");
        assertEquals(400,call("POST","/api/privacy/backup/restore",bearer(token),
                json.writeValueAsString(Map.of("passphrase",passphrase,"backup",backup,"restoreToken",restoreToken,
                        "confirmation","NO"))).statusCode());
        assertEquals(200,call("POST","/api/security/reauth",bearer(otherToken),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        assertEquals(409,call("POST","/api/privacy/backup/restore",bearer(otherToken),json.writeValueAsString(input)).statusCode());
        jdbc.sql("INSERT INTO accounts(user_id,name,type,balance,opening_balance,currency,archived) VALUES(:user,'New fixture entry','BANK',0,0,'INR',0)")
                .param("user",owner.getId()).update();
        assertEquals(409,call("POST","/api/privacy/backup/restore",bearer(token),json.writeValueAsString(input)).statusCode());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM transactions WHERE user_id=:user").param("user",owner.getId()).query(Integer.class).single());
        jdbc.sql("DELETE FROM accounts WHERE user_id=:user").param("user",owner.getId()).update();
        // Force a late insert failure to prove accounts, transactions and loan rows roll back together.
        jdbc.sql("ALTER TABLE savings_goals ADD CONSTRAINT fixture_restore_goal_limit " +
                "CHECK (name <> 'Fictional recovery drill goal')").update();
        try {
            assertEquals(500,call("POST","/api/privacy/backup/restore",bearer(token),json.writeValueAsString(input)).statusCode());
        } finally {
            jdbc.sql("ALTER TABLE savings_goals DROP CHECK fixture_restore_goal_limit").update();
        }
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM accounts WHERE user_id=:user").param("user",owner.getId()).query(Integer.class).single());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM loans WHERE user_id=:user").param("user",owner.getId()).query(Integer.class).single());
        var restore=call("POST","/api/privacy/backup/restore",bearer(token),json.writeValueAsString(input));
        assertEquals(200,restore.statusCode(),restore.body());assertEquals("RESTORED",body(restore).get("status").asText());
        assertEquals(2,jdbc.sql("SELECT COUNT(*) FROM accounts WHERE user_id=:user").param("user",owner.getId()).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM refunds WHERE user_id=:user").param("user",owner.getId()).query(Integer.class).single());
        long restoredAccount=jdbc.sql("SELECT id FROM accounts WHERE user_id=:user AND currency='INR'")
                .param("user",owner.getId()).query(Long.class).single();
        long restoredForeign=jdbc.sql("SELECT id FROM accounts WHERE user_id=:user AND currency='USD'")
                .param("user",owner.getId()).query(Long.class).single();
        long restoredLoan=jdbc.sql("SELECT id FROM loans WHERE user_id=:user").param("user",owner.getId()).query(Long.class).single();
        assertNotEquals(account,restoredAccount);assertNotEquals(originalLoan,restoredLoan);
        assertEquals(5,jdbc.sql("SELECT COUNT(*) FROM loan_events WHERE loan_id=:loan AND account_id=:account AND user_id=:user")
                .param("loan",restoredLoan).param("account",restoredAccount).param("user",owner.getId()).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM loan_events r JOIN loan_events e ON e.id=r.reverses_event_id WHERE r.loan_id=:loan AND r.user_id=:user AND r.kind='REVERSAL' AND e.kind='INTEREST' AND e.loan_id=:loan")
                .param("loan",restoredLoan).param("user",owner.getId()).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM savings_goals WHERE user_id=:user AND account_id=:account")
                .param("user",owner.getId()).param("account",restoredAccount).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM account_reconciliations WHERE account_id=:account")
                .param("account",restoredAccount).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM fx_transfers WHERE user_id=:user AND source_account_id=:source AND destination_account_id=:destination AND source_fee=1 AND rate=0.5")
                .param("user",owner.getId()).param("source",restoredAccount).param("destination",restoredForeign)
                .query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM fx_valuation_rates WHERE user_id=:user AND currency='USD' AND ledger_currency='INR' AND ledger_per_unit=83.123456789012")
                .param("user",owner.getId()).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM recurring_occurrences o JOIN recurring_plans p ON p.id=o.plan_id WHERE p.user_id=:user AND p.source_id=:account AND o.action='SKIP'")
                .param("user",owner.getId()).param("account",restoredAccount).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM recurring_plans s JOIN recurring_plans p ON p.id=s.replaces_plan_id WHERE s.user_id=:user AND p.user_id=:user AND p.title='Fictional reminder' AND s.title='Fictional successor' AND s.source_id=:account")
                .param("user",owner.getId()).param("account",restoredAccount).query(Integer.class).single());
        long restoredTransaction=jdbc.sql("SELECT id FROM transactions WHERE user_id=:user")
                .param("user",owner.getId()).query(Long.class).single();
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM receipt_attachments WHERE transaction_id=:transaction AND media_type='image/png'")
                .param("transaction",restoredTransaction).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM statement_posted_rows WHERE user_id=:user AND account_id=:account AND transaction_id=:transaction AND row_hash=:hash")
                .param("user",owner.getId()).param("account",restoredAccount).param("transaction",restoredTransaction)
                .param("hash",statementHash).query(Integer.class).single());
        jdbc.sql("UPDATE users SET onboarded=1 WHERE id=:user").param("user",owner.getId()).update();
        var reviewedAgain=call("POST","/api/statements/review",bearer(token),json.writeValueAsString(Map.of(
                "accountId",restoredAccount,"rows",List.of(Map.of("date",statementDate,
                        "description","Fictional purchase","debit","12.50")))));
        assertEquals(200,reviewedAgain.statusCode(),reviewedAgain.body());
        assertEquals("ALREADY_POSTED",body(reviewedAgain).get("rows").get(0).get("status").asText());
        assertEquals(0,new java.math.BigDecimal("6.00").compareTo(jdbc.sql("SELECT outstanding FROM loans WHERE id=:loan")
                .param("loan",restoredLoan).query(java.math.BigDecimal.class).single()));
        assertEquals(0,new java.math.BigDecimal("62.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:account")
                .param("account",restoredAccount).query(java.math.BigDecimal.class).single()));
        assertEquals(0,new java.math.BigDecimal("60.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:account")
                .param("account",restoredForeign).query(java.math.BigDecimal.class).single()));
        assertEquals("ALREADY_RESTORED",body(call("POST","/api/privacy/backup/restore",bearer(token),
                json.writeValueAsString(input))).get("status").asText());
        assertFalse(body(call("POST","/api/privacy/backup/preview",bearer(token),previewInput))
                .get("restoreAvailable").asBoolean());
    }
    @Test void encryptedCancelledOpeningRestoresWithoutReopeningDebtOrMovingCash() throws Exception {
        String passphrase="fictional cancelled loan backup";
        jdbc.sql("UPDATE accounts SET opening_balance=100 WHERE id=:account").param("account",account).update();
        var opened=call("POST","/api/loans",bearer(token),json.writeValueAsString(Map.of(
                "requestId",UUID.randomUUID().toString(),"accountId",account,"direction","LENT",
                "party","Fictional friend","amount","10.00")));
        assertEquals(200,opened.statusCode(),opened.body());long loan=body(opened).get("id").asLong();
        var cancelled=call("POST","/api/loans/"+loan+"/cancel-opening",bearer(token),
                json.writeValueAsString(Map.of("requestId",UUID.randomUUID().toString())));
        assertEquals(200,cancelled.statusCode(),cancelled.body());
        assertEquals(0,new java.math.BigDecimal("100.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:account")
                .param("account",account).query(java.math.BigDecimal.class).single()));
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),"{\"password\":\"Test-only-Password1!\"}").statusCode());
        JsonNode backup=body(call("POST","/api/privacy/backup",bearer(token),json.writeValueAsString(Map.of("passphrase",passphrase))));
        String input=json.writeValueAsString(Map.of("passphrase",passphrase,"backup",backup));
        jdbc.sql("DELETE FROM loan_events WHERE user_id=:user AND kind='REVERSAL'").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM loan_events WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM loans WHERE user_id=:user").param("user",owner.getId()).update();
        jdbc.sql("DELETE FROM accounts WHERE user_id=:user").param("user",owner.getId()).update();
        JsonNode preview=body(call("POST","/api/privacy/backup/preview",bearer(token),input));
        assertTrue(preview.get("restoreAvailable").asBoolean(),preview.toString());
        var restore=call("POST","/api/privacy/backup/restore",bearer(token),json.writeValueAsString(Map.of(
                "passphrase",passphrase,"backup",backup,"restoreToken",preview.get("restoreToken").asText(),
                "confirmation","RESTORE MY EMPTY LEDGER")));
        assertEquals(200,restore.statusCode(),restore.body());
        long restoredLoan=jdbc.sql("SELECT id FROM loans WHERE user_id=:user").param("user",owner.getId()).query(Long.class).single();
        assertEquals(0,new java.math.BigDecimal("0.00").compareTo(jdbc.sql("SELECT outstanding FROM loans WHERE id=:loan")
                .param("loan",restoredLoan).query(java.math.BigDecimal.class).single()));
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM loan_events r JOIN loan_events o ON o.id=r.reverses_event_id " +
                "WHERE r.loan_id=:loan AND r.kind='REVERSAL' AND o.kind='OPEN'")
                .param("loan",restoredLoan).query(Integer.class).single());
        assertEquals(0,new java.math.BigDecimal("100.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE user_id=:user")
                .param("user",owner.getId()).query(java.math.BigDecimal.class).single()));
    }
    @Test void encryptedSharedHistoryRestoresOwnedLinksAndGroupBalances() throws Exception {
        long user=owner.getId();String passphrase="fictional shared backup 123";
        jdbc.sql("UPDATE accounts SET opening_balance=100,created_at=UTC_TIMESTAMP(6) WHERE id=:account")
                .param("account",account).update();
        jdbc.sql("INSERT INTO friends(owner_id,name,archived,created_at,updated_at) VALUES(:user,'Fictional restore friend',0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
                .param("user",user).update();
        long friend=jdbc.sql("SELECT id FROM friends WHERE owner_id=:user AND name='Fictional restore friend'")
                .param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO expense_groups(owner_id,name,archived,created_at,updated_at) VALUES(:user,'Fictional restore group',0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
                .param("user",user).update();
        long group=jdbc.sql("SELECT id FROM expense_groups WHERE owner_id=:user AND name='Fictional restore group'")
                .param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO expense_group_members(group_id,friend_id,active,joined_at) VALUES(:group,:friend,1,UTC_TIMESTAMP(6))")
                .param("group",group).param("friend",friend).update();
        jdbc.sql("INSERT INTO shared_expenses(owner_id,group_id,title,amount,spent_at,split_mode,voided,created_at,updated_at) VALUES(:user,:group,'Fictional shared meal',10,UTC_TIMESTAMP(6),'EXACT',0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
                .param("user",user).param("group",group).update();
        long expense=jdbc.sql("SELECT id FROM shared_expenses WHERE owner_id=:user AND title='Fictional shared meal'")
                .param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO shared_expense_splits(shared_expense_id,participant_key,amount,created_at) VALUES(:expense,'OWNER',2,UTC_TIMESTAMP(6))")
                .param("expense",expense).update();
        jdbc.sql("INSERT INTO shared_expense_splits(shared_expense_id,friend_id,participant_key,amount,created_at) VALUES(:expense,:friend,:key,8,UTC_TIMESTAMP(6))")
                .param("expense",expense).param("friend",friend).param("key","FRIEND:"+friend).update();
        jdbc.sql("INSERT INTO group_settlements(owner_id,group_id,from_friend_id,amount,client_request_id,voided,settled_at,created_at) VALUES(:user,:group,:friend,3,:key,0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
                .param("user",user).param("group",group).param("friend",friend)
                .param("key",UUID.randomUUID().toString()).update();
        var cash=call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","INCOME","amount","4.00","destinationAccountId",account,
                "description","Fictional group repayment")));
        assertEquals(201,cash.statusCode(),cash.body());
        long cashId=body(cash).get("id").asLong();
        jdbc.sql("UPDATE group_settlements SET linked_transaction_id=:transaction WHERE owner_id=:user AND group_id=:group")
                .param("transaction",cashId).param("user",user).param("group",group).update();
        long firstSettlement=jdbc.sql("SELECT id FROM group_settlements WHERE owner_id=:user AND group_id=:group")
                .param("user",user).param("group",group).query(Long.class).single();
        var third=call("POST","/api/groups/"+group+"/settlements",bearer(token),json.writeValueAsString(Map.of(
                "clientRequestId",UUID.randomUUID().toString(),"fromFriendId",friend,"amount","1.00")));
        assertEquals(201,third.statusCode(),third.body());
        long thirdSettlement=body(third).get("id").asLong();
        assertEquals(200,call("POST","/api/groups/"+group+"/settlements/cash-allocation",bearer(token),
                json.writeValueAsString(Map.of("transactionId",cashId,"expectedRevision",0,
                        "settlementIds",List.of(firstSettlement,thirdSettlement)))).statusCode());
        var secondCash=call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","INCOME","amount","2.00","destinationAccountId",account,
                "description","Fictional second partial repayment")));
        assertEquals(201,secondCash.statusCode(),secondCash.body());
        long secondCashId=body(secondCash).get("id").asLong();
        var secondMatch=call("POST","/api/groups/"+group+"/settlements/from-cash-entry",bearer(token),
                json.writeValueAsString(Map.of("settlement",Map.of(
                                "clientRequestId",UUID.randomUUID().toString(),"fromFriendId",friend,"amount","2.00"),
                        "cashEntry",Map.of("transactionId",secondCashId,"expectedRevision",0))));
        assertEquals(201,secondMatch.statusCode(),secondMatch.body());
        var image=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",image);
        jdbc.sql("INSERT INTO receipt_attachments(shared_expense_id,media_type,image) VALUES(:expense,'image/png',:image)")
                .param("expense",expense).param("image",image.toByteArray()).update();
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),"{\"password\":\"Test-only-Password1!\"}").statusCode());
        JsonNode backup=body(call("POST","/api/privacy/backup",bearer(token),json.writeValueAsString(Map.of("passphrase",passphrase))));
        String previewInput=json.writeValueAsString(Map.of("passphrase",passphrase,"backup",backup));
        jdbc.sql("DELETE FROM receipt_attachments WHERE shared_expense_id=:expense").param("expense",expense).update();
        jdbc.sql("DELETE FROM group_settlements WHERE owner_id=:user").param("user",user).update();
        jdbc.sql("DELETE FROM transactions WHERE user_id=:user").param("user",user).update();
        jdbc.sql("DELETE FROM shared_expense_splits WHERE shared_expense_id=:expense").param("expense",expense).update();
        jdbc.sql("DELETE FROM shared_expenses WHERE owner_id=:user").param("user",user).update();
        jdbc.sql("DELETE FROM expense_group_members WHERE group_id=:group").param("group",group).update();
        jdbc.sql("DELETE FROM expense_groups WHERE owner_id=:user").param("user",user).update();
        jdbc.sql("DELETE FROM friends WHERE owner_id=:user").param("user",user).update();
        jdbc.sql("DELETE FROM accounts WHERE user_id=:user").param("user",user).update();
        JsonNode preview=body(call("POST","/api/privacy/backup/preview",bearer(token),previewInput));
        assertTrue(preview.get("restoreAvailable").asBoolean(),preview.toString());
        String restoreInput=json.writeValueAsString(Map.of("passphrase",passphrase,"backup",backup,
                "restoreToken",preview.get("restoreToken").asText(),"confirmation","RESTORE MY EMPTY LEDGER"));
        var restored=call("POST","/api/privacy/backup/restore",bearer(token),restoreInput);
        assertEquals(200,restored.statusCode(),restored.body());
        long newFriend=jdbc.sql("SELECT id FROM friends WHERE owner_id=:user AND name='Fictional restore friend'")
                .param("user",user).query(Long.class).single();
        long newGroup=jdbc.sql("SELECT id FROM expense_groups WHERE owner_id=:user AND name='Fictional restore group'")
                .param("user",user).query(Long.class).single();
        long newExpense=jdbc.sql("SELECT id FROM shared_expenses WHERE owner_id=:user AND group_id=:group")
                .param("user",user).param("group",newGroup).query(Long.class).single();
        assertNotEquals(friend,newFriend);assertNotEquals(group,newGroup);
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM shared_expense_splits WHERE shared_expense_id=:expense AND friend_id=:friend AND participant_key=:key AND amount=8")
                .param("expense",newExpense).param("friend",newFriend).param("key","FRIEND:"+newFriend).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM receipt_attachments WHERE shared_expense_id=:expense")
                .param("expense",newExpense).query(Integer.class).single());
        assertEquals(3,jdbc.sql("SELECT COUNT(*) FROM group_settlements s JOIN transactions t ON t.id=s.linked_transaction_id " +
                "WHERE s.owner_id=:user AND t.user_id=:user AND s.group_id=:group")
                .param("user",user).param("group",newGroup).query(Integer.class).single());
        assertEquals(2,jdbc.sql("SELECT COUNT(*) FROM group_settlements s WHERE s.owner_id=:user " +
                "AND s.group_id=:group AND s.linked_transaction_id=(SELECT linked_transaction_id FROM group_settlements " +
                "WHERE owner_id=:user AND group_id=:group AND amount=3 LIMIT 1)")
                .param("user",user).param("group",newGroup).query(Integer.class).single());
        assertEquals(0,new java.math.BigDecimal("106.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:account")
                .param("account",jdbc.sql("SELECT id FROM accounts WHERE user_id=:user")
                        .param("user",user).query(Long.class).single()).query(java.math.BigDecimal.class).single()));
        JsonNode balances=body(call("GET","/api/groups/"+newGroup+"/balances",bearer(token),null));
        assertEquals(0,new java.math.BigDecimal("10.00").compareTo(new java.math.BigDecimal(balances.get("totalExpenses").asText())));
        boolean found=false;for(JsonNode item:balances.get("balances"))if(item.get("friendId")!=null && item.get("friendId").asLong()==newFriend){
            assertEquals(0,new java.math.BigDecimal("-2.00").compareTo(new java.math.BigDecimal(item.get("netBalance").asText())));found=true;}
        assertTrue(found);
        assertEquals("ALREADY_RESTORED",body(call("POST","/api/privacy/backup/restore",bearer(token),restoreInput)).get("status").asText());
    }
    @Test void encryptedUpiReviewRestoresOriginalEventIdDuplicateLinkAndReceipt() throws Exception {
        long user=owner.getId();String passphrase="fictional UPI backup 123";
        jdbc.sql("UPDATE accounts SET opening_balance=100,created_at=UTC_TIMESTAMP(6) WHERE id=:account")
                .param("account",account).update();
        String occurred=java.time.Instant.now().minusSeconds(60).toString();
        String firstEvent=UUID.randomUUID().toString(),secondEvent=UUID.randomUUID().toString();
        Map<String,Object> firstInput=Map.of("clientEventId",firstEvent,"direction","DEBIT","amount","6.25",
                "sourcePackage","com.test.upi","referenceId","FIXTURE-UPI-123","occurredAt",occurred);
        Map<String,Object> secondInput=Map.of("clientEventId",secondEvent,"direction","DEBIT","amount","6.25",
                "sourcePackage","com.test.upi","referenceId","FIXTURE-UPI-123","occurredAt",occurred);
        var first=call("POST","/api/upi/captures",bearer(token),json.writeValueAsString(firstInput));
        assertEquals(201,first.statusCode());long oldFirst=body(first).get("id").asLong();
        assertEquals(200,call("POST","/api/upi/review",bearer(token),json.writeValueAsString(Map.of(
                "captureId",oldFirst,"action","CONFIRM","accountId",account))).statusCode());
        var second=call("POST","/api/upi/captures",bearer(token),json.writeValueAsString(secondInput));
        assertEquals(201,second.statusCode());long oldSecond=body(second).get("id").asLong();
        assertEquals("POSSIBLE_DUPLICATE",body(second).get("status").asText());
        var image=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",image);
        jdbc.sql("INSERT INTO receipt_attachments(upi_capture_id,media_type,image) VALUES(:capture,'image/png',:image)")
                .param("capture",oldSecond).param("image",image.toByteArray()).update();
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),"{\"password\":\"Test-only-Password1!\"}").statusCode());
        JsonNode backup=body(call("POST","/api/privacy/backup",bearer(token),json.writeValueAsString(Map.of("passphrase",passphrase))));
        String previewInput=json.writeValueAsString(Map.of("passphrase",passphrase,"backup",backup));
        jdbc.sql("DELETE FROM receipt_attachments WHERE upi_capture_id=:capture").param("capture",oldSecond).update();
        jdbc.sql("DELETE FROM upi_captures WHERE user_id=:user").param("user",user).update();
        jdbc.sql("DELETE FROM transactions WHERE user_id=:user").param("user",user).update();
        jdbc.sql("DELETE FROM accounts WHERE user_id=:user").param("user",user).update();
        JsonNode preview=body(call("POST","/api/privacy/backup/preview",bearer(token),previewInput));
        assertTrue(preview.get("restoreAvailable").asBoolean(),preview.toString());
        String restoreInput=json.writeValueAsString(Map.of("passphrase",passphrase,"backup",backup,
                "restoreToken",preview.get("restoreToken").asText(),"confirmation","RESTORE MY EMPTY LEDGER"));
        var restored=call("POST","/api/privacy/backup/restore",bearer(token),restoreInput);
        assertEquals(200,restored.statusCode(),restored.body());
        long newFirst=jdbc.sql("SELECT id FROM upi_captures WHERE user_id=:user AND client_event_id=:event")
                .param("user",user).param("event",firstEvent).query(Long.class).single();
        long newSecond=jdbc.sql("SELECT id FROM upi_captures WHERE user_id=:user AND client_event_id=:event")
                .param("user",user).param("event",secondEvent).query(Long.class).single();
        assertNotEquals(oldFirst,newFirst);assertNotEquals(oldSecond,newSecond);
        assertEquals(newFirst,jdbc.sql("SELECT possible_duplicate_of_capture_id FROM upi_captures WHERE id=:id")
                .param("id",newSecond).query(Long.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM upi_captures u JOIN transactions t ON t.id=u.linked_transaction_id WHERE u.id=:capture AND u.status='CONFIRMED' AND t.user_id=:user AND t.payment_source='UPI'")
                .param("capture",newFirst).param("user",user).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM receipt_attachments WHERE upi_capture_id=:capture")
                .param("capture",newSecond).query(Integer.class).single());
        JsonNode restoredCapture=body(call("GET","/api/upi/captures/"+newFirst,bearer(token),null));
        assertEquals(firstEvent,restoredCapture.get("clientEventId").asText());
        assertEquals("com.test.upi",restoredCapture.get("sourcePackage").asText());
        assertEquals("FIXTURE-UPI-123",restoredCapture.get("referenceId").asText());
        assertEquals(0,new java.math.BigDecimal("6.25").compareTo(restoredCapture.get("amount").decimalValue()));
        assertEquals(java.time.Instant.parse(occurred).truncatedTo(java.time.temporal.ChronoUnit.MICROS),
                java.time.Instant.parse(restoredCapture.get("occurredAt").asText()));
        JsonNode restoredPayment=body(call("GET","/api/transactions/"+restoredCapture.get("linkedTransactionId").asLong(),
                bearer(token),null));
        assertEquals(java.time.Instant.parse(occurred).truncatedTo(java.time.temporal.ChronoUnit.MICROS),
                java.time.Instant.parse(restoredPayment.get("occurredAt").asText()));
        var repeated=call("POST","/api/upi/captures",bearer(token),json.writeValueAsString(firstInput));
        assertEquals(200,repeated.statusCode(),repeated.body());assertEquals(newFirst,body(repeated).get("id").asLong());
        assertEquals(409,call("POST","/api/upi/review",bearer(token),json.writeValueAsString(Map.of(
                "captureId",newFirst,"action","CONFIRM","accountId",jdbc.sql("SELECT id FROM accounts WHERE user_id=:user")
                        .param("user",user).query(Long.class).single()))).statusCode());
        assertEquals(0,new java.math.BigDecimal("93.75").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE user_id=:user")
                .param("user",user).query(java.math.BigDecimal.class).single()));
        assertEquals("ALREADY_RESTORED",body(call("POST","/api/privacy/backup/restore",bearer(token),restoreInput)).get("status").asText());
    }
    @Test void localAccountDeletionRequiresReviewedImpactAndErasesOnlyDisposableOwner() throws Exception {
        long user=owner.getId();
        assertEquals(403,call("POST","/api/privacy/deletion/preview",bearer(token),"{}").statusCode());
        jdbc.sql("INSERT INTO categories(user_id,name,type,archived) VALUES(:user,'Fictional food','EXPENSE',0)")
                .param("user",user).update();
        long category=jdbc.sql("SELECT id FROM categories WHERE user_id=:user AND name='Fictional food'")
                .param("user",user).query(Long.class).single();
        long transaction=body(call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","EXPENSE","amount","10.00","sourceAccountId",account,"categoryId",category,
                "description","Disposable purchase")))).get("id").asLong();
        jdbc.sql("INSERT INTO statement_posted_rows(user_id,account_id,row_hash,transaction_id,created_at) VALUES(:user,:account,:hash,:transaction,UTC_TIMESTAMP(6))")
                .param("user",user).param("account",account).param("hash","a".repeat(64)).param("transaction",transaction).update();
        jdbc.sql("INSERT INTO statement_reviews(user_id,account_id,token_hash,rows_json,expires_at) VALUES(:user,:account,:hash,'[]',DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 15 MINUTE))")
                .param("user",user).param("account",account).param("hash","b".repeat(64)).update();
        assertEquals(201,call("POST","/api/transactions/"+transaction+"/refunds",bearer(token),
                "{\"amount\":\"1.00\",\"reason\":\"Fixture refund\"}").statusCode());
        jdbc.sql("INSERT INTO receipt_attachments(transaction_id,media_type,image) VALUES(:transaction,'image/jpeg',:image)")
                .param("transaction",transaction).param("image","fixture image".getBytes()).update();
        jdbc.sql("INSERT INTO budgets(user_id,category_id,limit_amount,budget_year,budget_month) VALUES(:user,:category,50,2026,12)")
                .param("user",user).param("category",category).update();
        jdbc.sql("INSERT INTO account_reconciliations(account_id,request_id,before_balance,after_balance,created_at) VALUES(:account,:key,91,91,UTC_TIMESTAMP(6))")
                .param("account",account).param("key",UUID.randomUUID().toString()).update();
        jdbc.sql("INSERT INTO loans(user_id,opening_account_id,direction,party,principal,outstanding,currency,created_at) VALUES(:user,:account,'LENT','Fictional party',5,5,'INR',UTC_TIMESTAMP(6))")
                .param("user",user).param("account",account).update();
        long loan=jdbc.sql("SELECT id FROM loans WHERE user_id=:user").param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,created_at) VALUES(:loan,:user,:account,:key,:fingerprint,'OPEN',5,-5,86,UTC_TIMESTAMP(6))")
                .param("loan",loan).param("user",user).param("account",account).param("key",UUID.randomUUID().toString())
                .param("fingerprint","0".repeat(64)).update();
        jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,created_at) VALUES(:loan,:user,:account,:key,:fingerprint,'INTEREST',2,2,88,UTC_TIMESTAMP(6))")
                .param("loan",loan).param("user",user).param("account",account).param("key",UUID.randomUUID().toString())
                .param("fingerprint","2".repeat(64)).update();
        long interestEvent=jdbc.sql("SELECT id FROM loan_events WHERE loan_id=:loan AND kind='INTEREST'")
                .param("loan",loan).query(Long.class).single();
        jdbc.sql("INSERT INTO loan_events(loan_id,user_id,account_id,request_id,request_fingerprint,kind,amount,account_delta,balance_after,reverses_event_id,created_at) VALUES(:loan,:user,:account,:key,:fingerprint,'REVERSAL',2,-2,86,:target,UTC_TIMESTAMP(6))")
                .param("loan",loan).param("user",user).param("account",account).param("key",UUID.randomUUID().toString())
                .param("fingerprint","3".repeat(64)).param("target",interestEvent).update();
        jdbc.sql("INSERT INTO savings_goals(user_id,account_id,name,target_amount,created_at) VALUES(:user,:account,'Fixture goal',20,UTC_TIMESTAMP(6))")
                .param("user",user).param("account",account).update();
        jdbc.sql("INSERT INTO accounts(user_id,name,type,balance,opening_balance,currency,archived) VALUES(:user,'Foreign fixture','BANK',0,0,'USD',0)")
                .param("user",user).update();
        long foreign=jdbc.sql("SELECT id FROM accounts WHERE user_id=:user AND currency='USD'").param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO fx_valuation_rates(user_id,currency,ledger_currency,ledger_per_unit,rate_date,request_id,fingerprint,created_at) VALUES(:user,'USD','INR',80,CURDATE(),:key,:fingerprint,UTC_TIMESTAMP(6))")
                .param("user",user).param("key",UUID.randomUUID().toString()).param("fingerprint","4".repeat(64)).update();
        jdbc.sql("INSERT INTO fx_transfers(user_id,source_account_id,destination_account_id,request_id,fingerprint,source_currency,destination_currency,source_amount,destination_amount,rate,source_fee,created_at) VALUES(:user,:source,:destination,:key,:fingerprint,'INR','USD',2,1,0.5,0,UTC_TIMESTAMP(6))")
                .param("user",user).param("source",account).param("destination",foreign).param("key",UUID.randomUUID().toString())
                .param("fingerprint","0".repeat(64)).update();
        jdbc.sql("INSERT INTO recurring_plans(user_id,client_id,fingerprint,title,type,amount,source_id,first_date,next_date,frequency,reminder_days,auto_post,paused) VALUES(:user,:key,:fingerprint,'Fixture plan','EXPENSE',2,:account,CURDATE(),CURDATE(),'MONTHLY',1,0,0)")
                .param("user",user).param("key",UUID.randomUUID().toString()).param("fingerprint","0".repeat(64)).param("account",account).update();
        long plan=jdbc.sql("SELECT id FROM recurring_plans WHERE user_id=:user").param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO recurring_occurrences(plan_id,due_date,action) VALUES(:plan,CURDATE(),'SKIP')")
                .param("plan",plan).update();
        jdbc.sql("INSERT INTO friends(owner_id,name,archived,created_at,updated_at) VALUES(:user,'Fixture friend',0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
                .param("user",user).update();
        long friend=jdbc.sql("SELECT id FROM friends WHERE owner_id=:user").param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO expense_groups(owner_id,name,archived,created_at,updated_at) VALUES(:user,'Fixture group',0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
                .param("user",user).update();
        long group=jdbc.sql("SELECT id FROM expense_groups WHERE owner_id=:user").param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO expense_group_members(group_id,friend_id,active,joined_at) VALUES(:group,:friend,1,UTC_TIMESTAMP(6))")
                .param("group",group).param("friend",friend).update();
        jdbc.sql("INSERT INTO shared_expenses(owner_id,group_id,title,amount,spent_at,created_at,updated_at,voided,source_transaction_id) VALUES(:user,:group,'Fixture split',10,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),0,:transaction)")
                .param("user",user).param("group",group).param("transaction",transaction).update();
        long shared=jdbc.sql("SELECT id FROM shared_expenses WHERE owner_id=:user").param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO shared_expense_splits(shared_expense_id,participant_key,amount,created_at) VALUES(:shared,'owner',10,UTC_TIMESTAMP(6))")
                .param("shared",shared).update();
        jdbc.sql("INSERT INTO group_settlements(owner_id,group_id,from_friend_id,amount,client_request_id,created_at,settled_at,voided) VALUES(:user,:group,:friend,2,:key,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),0)")
                .param("user",user).param("group",group).param("friend",friend).param("key",UUID.randomUUID().toString()).update();
        jdbc.sql("INSERT INTO upi_captures(user_id,client_event_id,direction,amount,source_package,occurred_at,received_at,status) VALUES(:user,:key,'DEBIT',1,'fixture.app',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),'PENDING_REVIEW')")
                .param("user",user).param("key",UUID.randomUUID().toString()).update();
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        JsonNode preview=body(call("POST","/api/privacy/deletion/preview",bearer(token),"{}"));
        assertEquals(1,preview.get("counts").get("transactions").asInt());
        assertEquals(1,preview.get("counts").get("sharedExpenses").asInt());
        assertEquals(1,preview.get("counts").get("upiReviews").asInt());
        assertEquals(3,preview.get("counts").get("loanEvents").asInt());
        assertEquals(1,preview.get("counts").get("postedStatementRows").asInt());
        assertEquals(1,preview.get("counts").get("valuationRates").asInt());
        String key=preview.get("previewToken").asText();
        assertEquals(400,call("POST","/api/privacy/deletion/confirm",bearer(token),
                json.writeValueAsString(Map.of("previewToken",key,"confirmation","NO"))).statusCode());
        var input=json.writeValueAsString(Map.of("previewToken",key,"confirmation","DELETE MY DHAN FOLIO DATA"));
        jdbc.sql("INSERT INTO categories(user_id,name,type,archived) VALUES(:user,'Changed after review','EXPENSE',0)")
                .param("user",user).update();
        assertEquals(409,call("POST","/api/privacy/deletion/confirm",bearer(token),input).statusCode());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM users WHERE id=:user").param("user",user).query(Integer.class).single());
        key=body(call("POST","/api/privacy/deletion/preview",bearer(token),"{}" )).get("previewToken").asText();
        input=json.writeValueAsString(Map.of("previewToken",key,"confirmation","DELETE MY DHAN FOLIO DATA"));
        assertEquals(204,call("POST","/api/privacy/deletion/confirm",bearer(token),input).statusCode());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM users WHERE id=:user").param("user",user).query(Integer.class).single());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM accounts WHERE user_id=:user").param("user",user).query(Integer.class).single());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM fx_valuation_rates WHERE user_id=:user").param("user",user).query(Integer.class).single());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM auth_sessions WHERE user_id=:user").param("user",user).query(Integer.class).single());
        assertEquals(401,call("GET","/api/auth/me",bearer(token),null).statusCode());
        assertEquals(200,call("GET","/api/auth/me",bearer(otherToken),null).statusCode());
    }
    @Test void localDeletionRollsBackIfAnotherOwnersRecordReferencesItsFriend() throws Exception {
        long user=owner.getId();
        jdbc.sql("INSERT INTO friends(owner_id,name,archived,created_at,updated_at) VALUES(:user,'Owner fixture friend',0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
                .param("user",user).update();
        long friend=jdbc.sql("SELECT id FROM friends WHERE owner_id=:user").param("user",user).query(Long.class).single();
        jdbc.sql("INSERT INTO expense_groups(owner_id,name,archived,created_at,updated_at) VALUES(:user,'Other fixture group',0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))")
                .param("user",other.getId()).update();
        long group=jdbc.sql("SELECT id FROM expense_groups WHERE owner_id=:user").param("user",other.getId()).query(Long.class).single();
        // Simulate an invalid cross-owner foreign key that the normal API would reject.
        jdbc.sql("INSERT INTO expense_group_members(group_id,friend_id,active,joined_at) VALUES(:group,:friend,1,UTC_TIMESTAMP(6))")
                .param("group",group).param("friend",friend).update();
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        String preview=body(call("POST","/api/privacy/deletion/preview",bearer(token),"{}"))
                .get("previewToken").asText();
        assertEquals(409,call("POST","/api/privacy/deletion/confirm",bearer(token),
                json.writeValueAsString(Map.of("previewToken",preview,"confirmation","DELETE MY DHAN FOLIO DATA"))).statusCode());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM users WHERE id=:user").param("user",user).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM accounts WHERE user_id=:user").param("user",user).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM friends WHERE owner_id=:user").param("user",user).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM expense_group_members WHERE group_id=:group")
                .param("group",group).query(Integer.class).single());
    }
    @Test void httpOwnershipCannotBeOverriddenByBodyOrQuery() throws Exception {
        var list=call("GET","/api/accounts?userId="+owner.getId(),bearer(otherToken),null);assertEquals(200,list.statusCode());assertEquals(0,body(list).size());
        String input=json.writeValueAsString(Map.of("userId",owner.getId(),"type","EXPENSE","amount",10,"sourceAccountId",account));
        assertEquals(404,call("POST","/api/transactions",bearer(otherToken),input).statusCode());
        assertEquals(404,call("PATCH","/api/accounts/"+account,bearer(otherToken),"{\"name\":\"stolen\"}").statusCode());
        assertEquals(0,new java.math.BigDecimal("100").compareTo(accounts.findById(account).orElseThrow().getBalance()));
    }
    @Test void httpIdempotencyAndValidation() throws Exception {
        String input=json.writeValueAsString(Map.of("clientRequestId",UUID.randomUUID().toString(),"type","EXPENSE","amount",10,"sourceAccountId",account));
        var a=call("POST","/api/transactions",bearer(token),input);var b=call("POST","/api/transactions",bearer(token),input);
        assertEquals(201,a.statusCode());assertEquals(201,b.statusCode());assertEquals(body(a).get("id"),body(b).get("id"));
        assertEquals(400,call("POST","/api/transactions",bearer(token),input.replace("EXPENSE","INVALID")).statusCode());
        assertEquals(400,call("POST","/api/transactions",bearer(token),"{").statusCode());
        assertEquals(0,new java.math.BigDecimal("90").compareTo(accounts.findById(account).orElseThrow().getBalance()));
    }
    @Test void archivedAccountsAreVisibleOnlyToTheirOwnerAndCanBeRestored() throws Exception {
        var created = call("POST", "/api/accounts", bearer(token),
                json.writeValueAsString(Map.of("name", "Archived wallet", "type", "WALLET", "initialBalance", 0)));
        assertEquals(201, created.statusCode());
        long id = body(created).get("id").asLong();
        assertEquals(204, call("DELETE", "/api/accounts/" + id, bearer(token), null).statusCode());
        assertEquals(1, body(call("GET", "/api/accounts/archived", bearer(token), null)).size());
        assertEquals(0, body(call("GET", "/api/accounts/archived", bearer(otherToken), null)).size());
        assertEquals(404, call("POST", "/api/accounts/" + id + "/restore", bearer(otherToken), null).statusCode());
        assertEquals(204, call("POST", "/api/accounts/" + id + "/restore", bearer(token), null).statusCode());
        assertEquals(0, body(call("GET", "/api/accounts/archived", bearer(token), null)).size());
    }

    @Test void refundHistoryShowsOnlyTheOwnersRecords() throws Exception {
        var expense = call("POST", "/api/transactions", bearer(token),
                json.writeValueAsString(Map.of("type", "EXPENSE", "amount", 20, "sourceAccountId", account)));
        assertEquals(201, expense.statusCode());
        String path = "/api/transactions/" + body(expense).get("id").asLong() + "/refunds";
        assertEquals(0, body(call("GET", path, bearer(token), null)).size());
        assertEquals(201, call("POST", path, bearer(token), "{\"amount\":2.50,\"reason\":\"Returned item\"}").statusCode());
        var history = call("GET", path, bearer(token), null);
        assertEquals(200, history.statusCode());
        assertEquals(1, body(history).size());
        assertEquals("Returned item", body(history).get(0).get("reason").asText());
        assertEquals(0, new java.math.BigDecimal("2.50").compareTo(body(history).get(0).get("amount").decimalValue()));
        assertEquals(404, call("GET", path, bearer(otherToken), null).statusCode());
        assertEquals(401, call("GET", path, null, null).statusCode());
    }

    @Test void registrationRejectsOversizedAndDuplicateCredentials() throws Exception {
        String input=json.writeValueAsString(Map.of("name","New","email",owner.getEmail(),"password","Test-only-Password1!"));
        assertEquals(409,call("POST","/api/users",null,input).statusCode());
        String huge=json.writeValueAsString(Map.of("name","New","email",UUID.randomUUID()+"@example.invalid","password","é".repeat(40)));
        var r=call("POST","/api/users",null,huge);assertEquals(400,r.statusCode());assertFalse(r.body().contains("stackTrace"));assertFalse(r.body().contains("password_hash"));
    }

    Long createCapture(String value) throws Exception {
        var r=call("POST","/api/upi/captures",bearer(token),json.writeValueAsString(Map.of(
            "clientEventId",UUID.randomUUID().toString(),"direction","DEBIT","amount",value,
            "sourcePackage","com.test.upi","occurredAt",java.time.Instant.now().toString())));
        assertEquals(201,r.statusCode());return body(r).get("id").asLong();
    }
    @Test void upiReviewDefaultsOmittedDuplicateFlagToFalse() throws Exception {
        Long id=createCapture("12.34");
        var r=call("POST","/api/upi/review",bearer(token),json.writeValueAsString(Map.of("captureId",id,"action","CONFIRM","accountId",account)));
        assertEquals(200,r.statusCode());assertEquals("CONFIRMED",body(r).get("status").asText());
        Long duplicate=createCapture("12.34");
        assertEquals(409,call("POST","/api/upi/review",bearer(token),json.writeValueAsString(Map.of("captureId",duplicate,"action","CONFIRM","accountId",account))).statusCode());
    }
    @Test void upiBatchDismissAcceptsOmittedOptionalFlag() throws Exception {
        Long a=createCapture("1"),b=createCapture("2");
        var r=call("POST","/api/upi/review/batch",bearer(token),json.writeValueAsString(Map.of("actions",List.of(Map.of("captureId",a,"action","DISMISS"),Map.of("captureId",b,"action","DISMISS")))));
        assertEquals(200,r.statusCode());assertEquals(2,body(r).get("processed").asInt());
    }

    @Test void receiptIsPrivateAndFollowsAConfirmedPayment() throws Exception {
        long capture = createCapture("22.50");
        String provisional = "/api/receipts/UPI_CAPTURE/" + capture;
        byte[] first = receiptPng(java.awt.Color.BLUE);
        byte[] second = receiptPng(java.awt.Color.RED);
        assertEquals(404, receipt("GET", provisional, token, null).statusCode());
        assertEquals(400, receipt("PUT", provisional, token, new byte[]{1, 2, 3}).statusCode());
        assertEquals(413, receipt("PUT", provisional, token, new byte[2 * 1024 * 1024 + 1]).statusCode());
        assertEquals(404, receipt("PUT", provisional, otherToken, first).statusCode());
        assertEquals(204, receipt("PUT", provisional, token, first).statusCode());
        assertEquals(404, receipt("GET", provisional, otherToken, null).statusCode());
        assertEquals(401, call("GET", provisional, null, null).statusCode());
        var confirmation = call("POST", "/api/upi/review", bearer(token), json.writeValueAsString(Map.of(
                "captureId", capture, "action", "CONFIRM", "accountId", account)));
        assertEquals(200, confirmation.statusCode(), confirmation.body());
        String transaction = "/api/receipts/TRANSACTION/" + body(confirmation).get("linkedTransactionId").asLong();
        assertEquals(404, receipt("GET", provisional, token, null).statusCode());
        var attached = receipt("GET", transaction, token, null);
        assertEquals(200, attached.statusCode());
        assertEquals("image/png", attached.headers().firstValue("Content-Type").orElseThrow());
        assertTrue(attached.headers().firstValue("Cache-Control").orElseThrow().contains("no-store"));
        assertArrayEquals(first, attached.body());
        assertEquals(204, receipt("PUT", transaction, token, second).statusCode());
        assertArrayEquals(second, receipt("GET", transaction, token, null).body());
        assertEquals(404, receipt("DELETE", transaction, otherToken, null).statusCode());
        assertEquals(204, receipt("DELETE", transaction, token, null).statusCode());
        assertEquals(404, receipt("GET", transaction, token, null).statusCode());
        assertEquals(0, new java.math.BigDecimal("77.50").compareTo(accounts.findById(account).orElseThrow().getBalance()));
    }

    private HttpResponse<byte[]> receipt(String operation, String path, String userToken, byte[] image) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Authorization", bearer(userToken)).timeout(Duration.ofSeconds(10));
        if (image != null) request.header("Content-Type", "image/png");
        return client.send(request.method(operation, image == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(image)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static byte[] receiptPng(java.awt.Color color) throws java.io.IOException {
        var image = new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, color.getRGB());
        var output = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    @Test void profileAndSessionChangesStayScopedToTheirOwner() throws Exception {
        var name = call("PATCH", "/api/profile", bearer(token), "{\"name\":\"New name\"}");
        assertEquals(200, name.statusCode());
        assertEquals("New name", body(name).get("name").asText());
        assertEquals("Other", body(call("GET", "/api/profile", bearer(otherToken), null)).get("name").asText());
        var spare = jwt.generateToken(owner.getId());
        var list = body(call("GET", "/api/profile/sessions", bearer(spare), null));
        assertEquals(2, list.size());
        String current = list.get(0).get("current").asBoolean() ? list.get(0).get("id").asText() : list.get(1).get("id").asText();
        assertEquals(204, call("DELETE", "/api/profile/sessions/" + current, bearer(otherToken), null).statusCode());
        assertEquals(200, call("GET", "/api/auth/me", bearer(spare), null).statusCode());
        assertEquals(204, call("POST", "/api/auth/logout", bearer(spare), null).statusCode());
        assertEquals(401, call("GET", "/api/auth/me", bearer(spare), null).statusCode());
        assertEquals(200, call("GET", "/api/auth/me", bearer(token), null).statusCode());
        var changed = call("POST", "/api/profile/password", bearer(token), json.writeValueAsString(Map.of(
                "currentPassword", "Test-only-Password1!", "newPassword", "Updated-Password2!")));
        assertEquals(204, changed.statusCode(), changed.body());
        assertEquals(401, call("GET", "/api/auth/me", bearer(token), null).statusCode());
        assertEquals(200, call("POST", "/api/auth/login", null, json.writeValueAsString(Map.of(
                "email", owner.getEmail(), "password", "Updated-Password2!"))).statusCode());
    }

    @Test void reconciliationsPreserveHistoryAndRejectStaleBalances() throws Exception {
        String path = "/api/accounts/" + account + "/reconciliations";
        String body = json.writeValueAsString(Map.of("requestId", UUID.randomUUID().toString(), "expectedBalance", 100,
                "actualBalance", 98.75, "note", "Counted cash"));
        assertEquals(404, call("POST", path, bearer(otherToken), body).statusCode());
        assertEquals(200, call("POST", path, bearer(token), body).statusCode());
        assertEquals(200, call("POST", path, bearer(token), body).statusCode());
        assertEquals(1, body(call("GET", path, bearer(token), null)).size());
        assertEquals(404, call("GET", path, bearer(otherToken), null).statusCode());
        String stale = json.writeValueAsString(Map.of("requestId", UUID.randomUUID().toString(), "expectedBalance", 100, "actualBalance", 80));
        assertEquals(409, call("POST", path, bearer(token), stale).statusCode());
        assertEquals(0, new java.math.BigDecimal("98.75").compareTo(accounts.findById(account).orElseThrow().getBalance()));
        assertEquals(0, body(call("GET", "/api/transactions", bearer(token), null)).size());
    }
    @Test void simultaneousReconciliationsCannotBothApplyTheSameStartingBalance() throws Exception {
        String path="/api/accounts/"+account+"/reconciliations";
        var start=new java.util.concurrent.CountDownLatch(1);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var first=pool.submit(()->{
                start.await();return call("POST",path,bearer(token),json.writeValueAsString(Map.of(
                        "requestId",UUID.randomUUID().toString(),"expectedBalance","100.00","actualBalance","98.00"))).statusCode();
            });
            var second=pool.submit(()->{
                start.await();return call("POST",path,bearer(token),json.writeValueAsString(Map.of(
                        "requestId",UUID.randomUUID().toString(),"expectedBalance","100.00","actualBalance","97.00"))).statusCode();
            });
            start.countDown();
            assertEquals(Set.of(200,409),Set.of(first.get(),second.get()));
        }
        assertEquals(1,body(call("GET",path,bearer(token),null)).size());
    }
    @Test void reviewedStatementPostsOnlySelectedUnmatchedRowsOnceAcrossReimport() throws Exception {
        jdbc.sql("UPDATE users SET onboarded=1 WHERE id IN (:owner,:other)")
                .param("owner",owner.getId()).param("other",other.getId()).update();
        jdbc.sql("INSERT INTO categories(user_id,name,type,archived) VALUES(:user,'Statement fixture','EXPENSE',0)")
                .param("user",owner.getId()).update();
        long category=jdbc.sql("SELECT id FROM categories WHERE user_id=:user AND name='Statement fixture'")
                .param("user",owner.getId()).query(Long.class).single();
        String date=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(1).toString();
        var rows=List.of(Map.of("date",date,"description","Fixture debit","debit","10.00"),
                Map.of("date",date,"description","Fixture credit","credit","5.00"));
        String reviewInput=json.writeValueAsString(Map.of("accountId",account,"rows",rows));
        assertEquals(401,call("POST","/api/statements/review",null,reviewInput).statusCode());
        assertEquals(404,call("POST","/api/statements/review",bearer(otherToken),reviewInput).statusCode());
        var preview=call("POST","/api/statements/review",bearer(token),reviewInput);
        assertEquals(200,preview.statusCode(),preview.body());
        assertEquals("UNMATCHED",body(preview).get("rows").get(0).get("status").asText());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM transactions WHERE user_id=:user").param("user",owner.getId()).query(Integer.class).single());
        String reviewToken=body(preview).get("reviewToken").asText();
        var selected=List.of(Map.of("line",2,"type","EXPENSE","categoryId",category));
        String confirm=json.writeValueAsString(Map.of("reviewToken",reviewToken,"selections",selected));
        assertEquals(409,call("POST","/api/statements/confirm",bearer(otherToken),confirm).statusCode());
        assertEquals(200,call("POST","/api/statements/confirm",bearer(token),confirm).statusCode());
        assertEquals("ALREADY_POSTED",body(call("POST","/api/statements/confirm",bearer(token),confirm)).get("status").asText());
        assertEquals(409,call("POST","/api/statements/confirm",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",reviewToken,"selections",List.of(Map.of("line",3,"type","INCOME"))))).statusCode());
        assertEquals(0,new java.math.BigDecimal("90.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:id")
                .param("id",account).query(java.math.BigDecimal.class).single()));
        var reimport=body(call("POST","/api/statements/review",bearer(token),reviewInput));
        assertEquals("ALREADY_POSTED",reimport.get("rows").get(0).get("status").asText());
        assertEquals("UNMATCHED",reimport.get("rows").get(1).get("status").asText());
        assertEquals(200,call("POST","/api/statements/confirm",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",reimport.get("reviewToken").asText(),"selections",List.of(Map.of(
                        "line",3,"type","INCOME"))))).statusCode());
        assertEquals(0,new java.math.BigDecimal("95.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:id")
                .param("id",account).query(java.math.BigDecimal.class).single()));
        assertEquals(2,jdbc.sql("SELECT COUNT(*) FROM statement_posted_rows WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
    }
    @Test void statementReviewRejectsAmbiguousRowsAndRollsBackInsufficientBatch() throws Exception {
        jdbc.sql("UPDATE users SET onboarded=1 WHERE id=:user").param("user",owner.getId()).update();
        String date=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(1).toString();
        var repeated=List.of(Map.of("date",date,"description","First purchase","debit","7.00"),
                Map.of("date",date,"description","Second purchase","debit","7.00"));
        var ambiguous=body(call("POST","/api/statements/review",bearer(token),
                json.writeValueAsString(Map.of("accountId",account,"rows",repeated))));
        assertEquals("AMBIGUOUS",ambiguous.get("rows").get(0).get("status").asText());
        assertEquals(409,call("POST","/api/statements/confirm",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",ambiguous.get("reviewToken").asText(),"selections",List.of(Map.of("line",2,"type","EXPENSE"))))).statusCode());
        var expensive=List.of(Map.of("date",date,"description","Large fixture","debit","80.00"),
                Map.of("date",date,"description","More than balance","debit","30.00"));
        String review=body(call("POST","/api/statements/review",bearer(token),
                json.writeValueAsString(Map.of("accountId",account,"rows",expensive)))).get("reviewToken").asText();
        assertEquals(409,call("POST","/api/statements/confirm",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",review,"selections",List.of(Map.of("line",2,"type","EXPENSE"),
                        Map.of("line",3,"type","EXPENSE"))))).statusCode());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM transactions WHERE user_id=:user").param("user",owner.getId()).query(Integer.class).single());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM statement_posted_rows WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
        assertEquals(0,new java.math.BigDecimal("100.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:id")
                .param("id",account).query(java.math.BigDecimal.class).single()));
    }
    @Test void statementReviewBlocksExistingLedgerMatchAndForeignCategory() throws Exception {
        jdbc.sql("UPDATE users SET onboarded=1 WHERE id IN (:owner,:other)")
                .param("owner",owner.getId()).param("other",other.getId()).update();
        String date=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(2).toString();
        String occurred=java.time.LocalDate.parse(date).atTime(12,0)
                .atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toString();
        assertEquals(201,call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","EXPENSE","amount","9.00","sourceAccountId",account,
                "description","Already in ledger","occurredAt",occurred))).statusCode());
        String existingInput=json.writeValueAsString(Map.of("accountId",account,"rows",List.of(
                Map.of("date",date,"description","Bank wording differs","debit","9.00"))));
        JsonNode existing=body(call("POST","/api/statements/review",bearer(token),existingInput));
        assertEquals("POSSIBLE_MATCH",existing.get("rows").get(0).get("status").asText());
        assertEquals(409,call("POST","/api/statements/confirm",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",existing.get("reviewToken").asText(),"selections",List.of(Map.of("line",2,"type","EXPENSE"))))).statusCode());
        jdbc.sql("INSERT INTO categories(user_id,name,type,archived) VALUES(:user,'Other private category','EXPENSE',0)")
                .param("user",other.getId()).update();
        long foreign=jdbc.sql("SELECT id FROM categories WHERE user_id=:user AND name='Other private category'")
                .param("user",other.getId()).query(Long.class).single();
        JsonNode unmatched=body(call("POST","/api/statements/review",bearer(token),json.writeValueAsString(Map.of(
                "accountId",account,"rows",List.of(Map.of("date",date,"description","Different amount","debit","3.00"))))));
        assertEquals("UNMATCHED",unmatched.get("rows").get(0).get("status").asText());
        assertEquals(404,call("POST","/api/statements/confirm",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",unmatched.get("reviewToken").asText(),"selections",List.of(Map.of(
                        "line",2,"type","EXPENSE","categoryId",foreign))))).statusCode());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM transactions WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
        assertEquals(0,jdbc.sql("SELECT COUNT(*) FROM statement_posted_rows WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
    }
    @Test void statementRowMatchesExistingEntryOnceWithoutPostingCash() throws Exception {
        jdbc.sql("UPDATE users SET onboarded=1 WHERE id=:user").param("user",owner.getId()).update();
        String date=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(2).toString();
        String occurred=java.time.LocalDate.parse(date).atTime(12,0)
                .atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toString();
        JsonNode transaction=body(call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","EXPENSE","amount","9.00","sourceAccountId",account,
                "description","Fictional shop","occurredAt",occurred))));
        long id=transaction.get("id").asLong();
        String input=json.writeValueAsString(Map.of("accountId",account,"rows",List.of(
                Map.of("date",date,"description","Different bank wording","debit","9.00"))));
        JsonNode preview=body(call("POST","/api/statements/review",bearer(token),input));
        JsonNode row=preview.get("rows").get(0);
        assertEquals("POSSIBLE_MATCH",row.get("status").asText());
        assertEquals(id,row.get("candidateTransactionId").asLong());
        String match=json.writeValueAsString(Map.of("reviewToken",preview.get("reviewToken").asText(),
                "line",2,"transactionId",id,"expectedRevision",row.get("candidateRevision").asLong()));
        assertEquals(409,call("POST","/api/statements/match",bearer(otherToken),match).statusCode());
        assertEquals(409,call("POST","/api/statements/match",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",preview.get("reviewToken").asText(),"line",2,"transactionId",id,
                "expectedRevision",row.get("candidateRevision").asLong()+1))).statusCode());
        assertEquals(200,call("POST","/api/statements/match",bearer(token),match).statusCode());
        assertEquals("ALREADY_MATCHED",body(call("POST","/api/statements/match",bearer(token),match)).get("status").asText());
        assertEquals("ALREADY_MATCHED",body(call("POST","/api/statements/review",bearer(token),input))
                .get("rows").get(0).get("status").asText());
        String alternate=json.writeValueAsString(Map.of("accountId",account,"rows",List.of(
                Map.of("date",date,"description","Another wording for same movement","debit","9.00"))));
        JsonNode possibleDuplicate=body(call("POST","/api/statements/review",bearer(token),alternate));
        assertEquals("AMBIGUOUS",possibleDuplicate.get("rows").get(0).get("status").asText());
        assertEquals(409,call("POST","/api/statements/confirm",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",possibleDuplicate.get("reviewToken").asText(),"selections",List.of(Map.of(
                        "line",2,"type","EXPENSE"))))).statusCode());
        assertEquals("MATCHED",jdbc.sql("SELECT match_kind FROM statement_posted_rows WHERE user_id=:user AND transaction_id=:id")
                .param("user",owner.getId()).param("id",id).query(String.class).single());
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        JsonNode export=body(call("GET","/api/privacy/export",bearer(token),null));
        assertEquals(16,export.get("version").asInt());
        assertEquals("MATCHED",export.get("statementPostedRows").get(0).get("match_kind").asText());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM transactions WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
        assertEquals(0,new java.math.BigDecimal("91.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:account")
                .param("account",account).query(java.math.BigDecimal.class).single()));
    }
    @Test void reviewedStatementUnmatchKeepsFingerprintAndAuditWithoutMovingCash() throws Exception {
        jdbc.sql("UPDATE users SET onboarded=1 WHERE id=:user").param("user",owner.getId()).update();
        String date=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(2).toString();
        String occurred=java.time.LocalDate.parse(date).atTime(12,0)
                .atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toString();
        long transaction=body(call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","EXPENSE","amount","9.00","sourceAccountId",account,
                "description","Fictional shop","occurredAt",occurred)))).get("id").asLong();
        String input=json.writeValueAsString(Map.of("accountId",account,"rows",List.of(
                Map.of("date",date,"description","Bank shop wording","debit","9.00"))));
        JsonNode beforeMatch=body(call("POST","/api/statements/review",bearer(token),input));
        JsonNode matchReview=body(call("POST","/api/statements/review",bearer(token),input));
        String match=json.writeValueAsString(Map.of("reviewToken",matchReview.get("reviewToken").asText(),
                "line",2,"transactionId",transaction,"expectedRevision",0));
        assertEquals(200,call("POST","/api/statements/match",bearer(token),match).statusCode());
        JsonNode afterMatch=body(call("POST","/api/statements/review",bearer(token),input));
        assertEquals("ALREADY_MATCHED",afterMatch.get("rows").get(0).get("status").asText());
        assertEquals(transaction,afterMatch.get("rows").get(0).get("candidateTransactionId").asLong());
        String requestId=UUID.randomUUID().toString();
        String unmatch=json.writeValueAsString(Map.of("reviewToken",afterMatch.get("reviewToken").asText(),
                "line",2,"transactionId",transaction,"expectedRevision",0,
                "requestId",requestId,"note","Bank row was linked to the wrong entry"));
        assertEquals(409,call("POST","/api/statements/unmatch",bearer(otherToken),unmatch).statusCode());
        assertEquals(409,call("POST","/api/statements/unmatch",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",afterMatch.get("reviewToken").asText(),"line",2,"transactionId",transaction,
                "expectedRevision",1,"requestId",requestId,"note","Bank row was linked to the wrong entry"))).statusCode());
        assertEquals(409,call("POST","/api/statements/unmatch",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",beforeMatch.get("reviewToken").asText(),"line",2,"transactionId",transaction,
                "expectedRevision",0,"requestId",UUID.randomUUID().toString(),"note","Old review"))).statusCode());
        assertEquals("UNLINKED",body(call("POST","/api/statements/unmatch",bearer(token),unmatch)).get("status").asText());
        assertEquals("ALREADY_UNLINKED",body(call("POST","/api/statements/unmatch",bearer(token),unmatch)).get("status").asText());
        JsonNode reimport=body(call("POST","/api/statements/review",bearer(token),input));
        assertEquals("UNLINKED_REVIEW_REQUIRED",reimport.get("rows").get(0).get("status").asText());
        assertEquals(transaction,reimport.get("rows").get(0).get("candidateTransactionId").asLong());
        assertEquals(0,reimport.get("rows").get(0).get("candidateRevision").asLong());
        assertEquals(409,call("POST","/api/statements/confirm",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",reimport.get("reviewToken").asText(),"selections",List.of(Map.of(
                        "line",2,"type","EXPENSE"))))).statusCode());
        assertEquals("UNLINKED",jdbc.sql("SELECT match_kind FROM statement_posted_rows WHERE user_id=:user AND transaction_id=:transaction")
                .param("user",owner.getId()).param("transaction",transaction).query(String.class).single());
        assertEquals(requestId,jdbc.sql("SELECT unlink_request_id FROM statement_posted_rows WHERE user_id=:user AND transaction_id=:transaction")
                .param("user",owner.getId()).param("transaction",transaction).query(String.class).single());
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        JsonNode exported=body(call("GET","/api/privacy/export",bearer(token),null));
        assertEquals(16,exported.get("version").asInt());
        JsonNode exportedLink=exported.get("statementPostedRows").get(0);
        assertEquals("UNLINKED",exportedLink.get("match_kind").asText());
        assertEquals("Bank row was linked to the wrong entry",exportedLink.get("unlink_note").asText());
        assertEquals(0,new java.math.BigDecimal("91.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:account")
                .param("account",account).query(java.math.BigDecimal.class).single()));
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM transactions WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
        body(call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","EXPENSE","amount","9.00","sourceAccountId",account,
                "description","Another fictional shop","occurredAt",occurred))));
        JsonNode ambiguous=body(call("POST","/api/statements/review",bearer(token),input));
        assertEquals("UNLINKED_REVIEW_REQUIRED",ambiguous.get("rows").get(0).get("status").asText());
        assertTrue(ambiguous.get("rows").get(0).get("candidateTransactionId").isNull());
    }
    @Test void reviewedStatementRelinkKeepsPriorUndoAndNeverMovesCash() throws Exception {
        jdbc.sql("UPDATE users SET onboarded=1 WHERE id=:user").param("user",owner.getId()).update();
        String date=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(2).toString();
        String occurred=java.time.LocalDate.parse(date).atTime(12,0)
                .atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toString();
        long transaction=body(call("POST","/api/transactions",bearer(token),json.writeValueAsString(Map.of(
                "type","EXPENSE","amount","9.00","sourceAccountId",account,
                "description","Fictional relink entry","occurredAt",occurred)))).get("id").asLong();
        String input=json.writeValueAsString(Map.of("accountId",account,"rows",List.of(
                Map.of("date",date,"description","Fictional bank row","debit","9.00"))));
        JsonNode first=body(call("POST","/api/statements/review",bearer(token),input));
        String match=json.writeValueAsString(Map.of("reviewToken",first.get("reviewToken").asText(),
                "line",2,"transactionId",transaction,"expectedRevision",0));
        assertEquals("MATCHED",body(call("POST","/api/statements/match",bearer(token),match)).get("status").asText());
        JsonNode linked=body(call("POST","/api/statements/review",bearer(token),input));
        String undo=json.writeValueAsString(Map.of("reviewToken",linked.get("reviewToken").asText(),
                "line",2,"transactionId",transaction,"expectedRevision",0,
                "requestId",UUID.randomUUID().toString(),"note","Fictional mistaken undo"));
        assertEquals("UNLINKED",body(call("POST","/api/statements/unmatch",bearer(token),undo)).get("status").asText());
        JsonNode reviewed=body(call("POST","/api/statements/review",bearer(token),input));
        assertEquals(transaction,reviewed.get("rows").get(0).get("candidateTransactionId").asLong());
        String relink=json.writeValueAsString(Map.of("reviewToken",reviewed.get("reviewToken").asText(),
                "line",2,"transactionId",transaction,"expectedRevision",0,
                "requestId",UUID.randomUUID().toString()));
        assertEquals(409,call("POST","/api/statements/relink",bearer(otherToken),relink).statusCode());
        assertEquals("RELINKED",body(call("POST","/api/statements/relink",bearer(token),relink)).get("status").asText());
        assertEquals("ALREADY_RELINKED",body(call("POST","/api/statements/relink",bearer(token),relink)).get("status").asText());
        JsonNode linkedAgain=body(call("POST","/api/statements/review",bearer(token),input));
        assertTrue(linkedAgain.get("rows").get(0).get("relinked").asBoolean());
        String repeated=json.writeValueAsString(Map.of("reviewToken",linkedAgain.get("reviewToken").asText(),
                "line",2,"transactionId",transaction,"expectedRevision",0,
                "requestId",json.readTree(relink).get("requestId").asText()));
        assertEquals("ALREADY_RELINKED",body(call("POST","/api/statements/relink",bearer(token),repeated)).get("status").asText());
        assertEquals(409,call("POST","/api/statements/unmatch",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",linkedAgain.get("reviewToken").asText(),"line",2,"transactionId",transaction,
                "expectedRevision",0,"requestId",UUID.randomUUID().toString(),"note","Second undo"))).statusCode());
        assertEquals(409,call("POST","/api/statements/confirm",bearer(token),json.writeValueAsString(Map.of(
                "reviewToken",reviewed.get("reviewToken").asText(),"selections",List.of(Map.of(
                        "line",2,"type","EXPENSE")) ))).statusCode());
        assertEquals("ALREADY_MATCHED",body(call("POST","/api/statements/review",bearer(token),input))
                .get("rows").get(0).get("status").asText());
        assertEquals(0,new java.math.BigDecimal("91.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:account")
                .param("account",account).query(java.math.BigDecimal.class).single()));
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM statement_relinks WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
        assertEquals(200,call("POST","/api/security/reauth",bearer(token),
                "{\"password\":\"Test-only-Password1!\"}").statusCode());
        JsonNode exported=body(call("GET","/api/privacy/export",bearer(token),null));
        assertEquals(16,exported.get("version").asInt());
        assertEquals(transaction,exported.get("statementRelinks").get(0).get("previous_transaction_id").asLong());
        assertEquals("Fictional mistaken undo",exported.get("statementPostedRows").get(0).get("unlink_note").asText());
    }
    @Test void simultaneousStatementReviewsCannotPostTheSameRowTwice() throws Exception {
        jdbc.sql("UPDATE users SET onboarded=1 WHERE id=:user").param("user",owner.getId()).update();
        String date=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(1).toString();
        String payload=json.writeValueAsString(Map.of("accountId",account,"rows",List.of(Map.of(
                "date",date,"description","Concurrent fixture","debit","6.00"))));
        String first=body(call("POST","/api/statements/review",bearer(token),payload)).get("reviewToken").asText();
        String second=body(call("POST","/api/statements/review",bearer(token),payload)).get("reviewToken").asText();
        var start=new java.util.concurrent.CountDownLatch(1);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var one=pool.submit(()->{start.await();return call("POST","/api/statements/confirm",bearer(token),
                    json.writeValueAsString(Map.of("reviewToken",first,"selections",List.of(Map.of("line",2,"type","EXPENSE"))))).statusCode();});
            var two=pool.submit(()->{start.await();return call("POST","/api/statements/confirm",bearer(token),
                    json.writeValueAsString(Map.of("reviewToken",second,"selections",List.of(Map.of("line",2,"type","EXPENSE"))))).statusCode();});
            start.countDown();assertEquals(Set.of(200,409),Set.of(one.get(),two.get()));
        }
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM transactions WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
        assertEquals(1,jdbc.sql("SELECT COUNT(*) FROM statement_posted_rows WHERE user_id=:user")
                .param("user",owner.getId()).query(Integer.class).single());
        assertEquals(0,new java.math.BigDecimal("94.00").compareTo(jdbc.sql("SELECT balance FROM accounts WHERE id=:account")
                .param("account",account).query(java.math.BigDecimal.class).single()));
    }

    @Test void googleChallengeCannotBeReusedOrMergeAccountsByEmail() throws Exception {
        String email = UUID.randomUUID() + "@example.invalid";
        String subject = UUID.randomUUID().toString();
        assertEquals(503, call("POST", "/api/auth/google/challenge", null, "{}").statusCode());
        String signedChallenge = jwt.googleChallenge(null);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> jwt.verifyGoogleChallenge(signedChallenge, owner.getId()));
        var verified = jwt.verifyGoogleChallenge(signedChallenge, null);
        var assertion = new com.pennypilot.service.GoogleIdentityService.Assertion(subject, email, "Google profile fixture", verified);
        String session = google.signIn(assertion).get("accessToken");
        assertEquals(200, call("GET", "/api/auth/me", bearer(session), null).statusCode());
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> google.signIn(assertion));
        var collision = new com.pennypilot.service.GoogleIdentityService.Assertion(UUID.randomUUID().toString(),
                owner.getEmail(), "Another Google profile", jwt.verifyGoogleChallenge(jwt.googleChallenge(null), null));
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> google.signIn(collision));
        assertNull(users.findById(owner.getId()).orElseThrow().getGoogleSubject());
    }

    @Test void publicHealthContainsNoDetailsAndOtherActuatorRoutesRemainProtected() throws Exception {
        var ready=call("GET","/actuator/health/readiness",null,null);assertEquals(200,ready.statusCode());assertEquals("UP",body(ready).get("status").asText());assertEquals(1,body(ready).size());
        assertEquals(200,call("GET","/actuator/health/liveness",null,null).statusCode());
        assertEquals(401,call("GET","/actuator/env",null,null).statusCode());
    }
}
