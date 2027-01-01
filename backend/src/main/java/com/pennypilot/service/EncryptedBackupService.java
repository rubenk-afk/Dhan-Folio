package com.pennypilot.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

@Service
public class EncryptedBackupService {
    static final String FORMAT="dhan-folio-encrypted-backup";
    static final String KDF="PBKDF2-HMAC-SHA256";
    static final int VERSION=1,ITERATIONS=310_000,MAX_PLAIN=20_000_000,MAX_CIPHER_B64=27_000_000;
    private static final String[] SECTIONS={"accounts","categories","transactions","refunds","budgets",
            "reconciliations","loans","loanEvents","savingsGoals","currencyTransfers","recurringPlans",
            "recurringOccurrences","friends","groups","groupMembers","sharedExpenses","sharedSplits",
            "groupSettlements","upiReviews","receipts","statementPostedRows","valuationRates"};
    private static final Map<String,Map<String,String>> LINKS=Map.ofEntries(
            Map.entry("transactions",Map.of("category_id","categories","source_account_id","accounts","destination_account_id","accounts")),
            Map.entry("refunds",Map.of("original_transaction_id","transactions","account_id","accounts")),
            Map.entry("budgets",Map.of("category_id","categories")),
            Map.entry("reconciliations",Map.of("account_id","accounts")),
            Map.entry("loans",Map.of("opening_account_id","accounts")),
            Map.entry("loanEvents",Map.of("loan_id","loans","account_id","accounts","reverses_event_id","loanEvents")),
            Map.entry("savingsGoals",Map.of("account_id","accounts")),
            Map.entry("currencyTransfers",Map.of("source_account_id","accounts","destination_account_id","accounts")),
            Map.entry("recurringPlans",Map.of("source_id","accounts","destination_id","accounts","category_id","categories","replaces_plan_id","recurringPlans")),
            Map.entry("recurringOccurrences",Map.of("plan_id","recurringPlans","transaction_id","transactions")),
            Map.entry("groupMembers",Map.of("group_id","groups","friend_id","friends")),
            Map.entry("sharedExpenses",Map.of("group_id","groups","paid_by_friend_id","friends","source_transaction_id","transactions","category_id","categories")),
            Map.entry("sharedSplits",Map.of("shared_expense_id","sharedExpenses","friend_id","friends")),
            Map.entry("groupSettlements",Map.of("group_id","groups","from_friend_id","friends","to_friend_id","friends",
                    "linked_transaction_id","transactions")),
            Map.entry("upiReviews",Map.of("linked_transaction_id","transactions","possible_duplicate_of_capture_id","upiReviews")),
            Map.entry("receipts",Map.of("transaction_id","transactions","shared_expense_id","sharedExpenses","upi_capture_id","upiReviews")),
            Map.entry("statementPostedRows",Map.of("account_id","accounts","transaction_id","transactions"))
    );
    private static final Map<String,Set<String>> REQUIRED_LINKS=Map.ofEntries(
            Map.entry("refunds",Set.of("original_transaction_id","account_id")),
            Map.entry("budgets",Set.of("category_id")),
            Map.entry("reconciliations",Set.of("account_id")),
            Map.entry("loans",Set.of("opening_account_id")),
            Map.entry("loanEvents",Set.of("loan_id","account_id")),
            Map.entry("savingsGoals",Set.of("account_id")),
            Map.entry("currencyTransfers",Set.of("source_account_id","destination_account_id")),
            Map.entry("recurringOccurrences",Set.of("plan_id")),
            Map.entry("groupMembers",Set.of("group_id","friend_id")),
            Map.entry("sharedExpenses",Set.of("group_id")),
            Map.entry("sharedSplits",Set.of("shared_expense_id")),
            Map.entry("groupSettlements",Set.of("group_id")),
            Map.entry("statementPostedRows",Set.of("account_id","transaction_id"))
    );
    private final JsonMapper json;
    private final PrivacyExportService exports;
    private final JdbcClient jdbc;
    private final SecureRandom random=new SecureRandom();
    public EncryptedBackupService(JsonMapper json,PrivacyExportService exports,JdbcClient jdbc){
        this.json=json;this.exports=exports;this.jdbc=jdbc;
    }
    public record Envelope(String format,int version,String kdf,int iterations,String salt,String nonce,String ciphertext){}
    public record Preview(String sourceEmail,String exportedAt,Map<String,Integer> counts,boolean restoreAvailable,String message){}
    private static ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Backup could not be decrypted or validated");}
    private static String encode(byte[] bytes){return Base64.getEncoder().encodeToString(bytes);}
    private static byte[] decode(String text,int max){
        if(text==null || text.length()>max)throw bad();
        try{return Base64.getDecoder().decode(text);}catch(IllegalArgumentException invalid){throw bad();}
    }
    private static byte[] header(Envelope envelope){return (FORMAT+"|"+VERSION+"|"+KDF+"|"+envelope.iterations()+"|"+
            envelope.salt()+"|"+envelope.nonce()).getBytes(StandardCharsets.US_ASCII);}
    private static SecretKeySpec derive(String passphrase,byte[] salt,int iterations) throws GeneralSecurityException {
        char[] chars=passphrase.toCharArray();PBEKeySpec spec=new PBEKeySpec(chars,salt,iterations,256);
        try{return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),"AES");}
        finally{spec.clearPassword();Arrays.fill(chars,'\0');}
    }
    private static void passphrase(String value){if(value==null || value.length()<12 || value.length()>200 || value.isBlank())
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a backup passphrase of 12 to 200 characters");}
    public Envelope create(long user,String passphrase){passphrase(passphrase);
        byte[] plaintext=json.writeValueAsString(exports.export(user)).getBytes(StandardCharsets.UTF_8);
        if(plaintext.length>MAX_PLAIN)throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Backup exceeds the local 20 MB limit");
        byte[] salt=new byte[16],nonce=new byte[12];random.nextBytes(salt);random.nextBytes(nonce);
        var envelope=new Envelope(FORMAT,VERSION,KDF,ITERATIONS,encode(salt),encode(nonce),null);
        try{Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,derive(passphrase,salt,ITERATIONS),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(header(envelope));
            return new Envelope(FORMAT,VERSION,KDF,ITERATIONS,envelope.salt(),envelope.nonce(),encode(cipher.doFinal(plaintext)));
        }catch(GeneralSecurityException failure){throw new IllegalStateException("Backup encryption failed",failure);}
        finally{Arrays.fill(plaintext,(byte)0);}
    }
    public JsonNode openSnapshot(long user,String passphrase,Envelope envelope){passphrase(passphrase);
        if(envelope==null || !FORMAT.equals(envelope.format()) || envelope.version()!=VERSION ||
                !KDF.equals(envelope.kdf()) || envelope.iterations()!=ITERATIONS)throw bad();
        byte[] salt=decode(envelope.salt(),64),nonce=decode(envelope.nonce(),32),encrypted=decode(envelope.ciphertext(),MAX_CIPHER_B64);
        if(salt.length!=16 || nonce.length!=12 || encrypted.length<16 || encrypted.length>MAX_PLAIN+16)throw bad();
        byte[] plaintext;
        try{Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,derive(passphrase,salt,ITERATIONS),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(header(envelope));plaintext=cipher.doFinal(encrypted);
        }catch(AEADBadTagException invalid){throw bad();}
        catch(GeneralSecurityException invalid){throw bad();}
        try{
            JsonNode snapshot=json.readTree(new String(plaintext,StandardCharsets.UTF_8));
            validate(snapshot);
            String email=snapshot.path("profile").path("email").asText();
            String current=jdbc.sql("SELECT email FROM users WHERE id=:user").param("user",user).query(String.class)
                    .optional().orElseThrow(EncryptedBackupService::bad);
            if(!current.equalsIgnoreCase(email))throw new ResponseStatusException(HttpStatus.CONFLICT,"Backup belongs to a different account email");
            return snapshot;
        }catch(ResponseStatusException rejected){throw rejected;}
        catch(Exception invalid){throw bad();}
        finally{Arrays.fill(plaintext,(byte)0);}
    }
    public Preview preview(long user,String passphrase,Envelope envelope){
        JsonNode snapshot=openSnapshot(user,passphrase,envelope);
        return new Preview(snapshot.path("profile").path("email").asText(),snapshot.path("exportedAt").asText(),
                validate(snapshot),false,"Authenticated file and links checked. No data was changed.");
    }
    static Map<String,Integer> validate(JsonNode root){
        if(root==null || !root.isObject() || !"dhan-folio-user-export".equals(root.path("format").asText()) ||
                (root.path("version").asInt()!=1 && root.path("version").asInt()!=2 &&
                        root.path("version").asInt()!=3 && root.path("version").asInt()!=4 &&
                        root.path("version").asInt()!=5 && root.path("version").asInt()!=6 && root.path("version").asInt()!=7 &&
                        (root.path("version").asInt()!=8 && root.path("version").asInt()!=9 && root.path("version").asInt()!=10 && root.path("version").asInt()!=11 && root.path("version").asInt()!=12 && root.path("version").asInt()!=13 && root.path("version").asInt()!=14 && root.path("version").asInt()!=15 && root.path("version").asInt()!=16)) ||
                !root.path("profile").isObject() ||
                root.path("profile").path("email").asText().isBlank() || root.path("exportedAt").asText().isBlank())throw bad();
        try{Instant.parse(root.path("exportedAt").asText());}catch(Exception invalid){throw bad();}
        Map<String,Set<Long>> ids=new LinkedHashMap<>();Map<String,Integer> counts=new LinkedHashMap<>();
        int version=root.path("version").asInt();
        for(String section:SECTIONS){JsonNode rows=root.path(section);
            if(version==1 && "statementPostedRows".equals(section) && rows.isMissingNode()){counts.put(section,0);ids.put(section,Set.of());continue;}
            if(version<7 && "valuationRates".equals(section)){
                if(!rows.isMissingNode() && !rows.isEmpty())throw bad();
                counts.put(section,0);ids.put(section,Set.of());continue;
            }
            if(!rows.isArray())throw bad();
            Set<Long> found=new LinkedHashSet<>();
            Set<String> occurrenceKeys=new LinkedHashSet<>();
            for(JsonNode row:rows){if(!row.isObject())throw bad();
                if(!"recurringOccurrences".equals(section) && !"statementPostedRows".equals(section)){
                    JsonNode id=row.path("id");if(!id.isIntegralNumber() || id.asLong()<=0 || !found.add(id.asLong()))throw bad();
                }else if(!occurrenceKeys.add("statementPostedRows".equals(section)?
                        row.path("account_id").asText()+"|"+row.path("row_hash").asText():
                        row.path("plan_id").asText()+"|"+row.path("due_date").asText()))throw bad();
            }
            ids.put(section,found);counts.put(section,rows.size());
        }
        for(var link:LINKS.entrySet())for(JsonNode row:root.path(link.getKey()))for(var relation:link.getValue().entrySet()){
            JsonNode value=row.get(relation.getKey());
            if((value==null || value.isNull()) && REQUIRED_LINKS.getOrDefault(link.getKey(),Set.of()).contains(relation.getKey()))throw bad();
            if(value!=null && !value.isNull() && (!value.isIntegralNumber() || !ids.get(relation.getValue()).contains(value.asLong())))throw bad();
        }
        for(JsonNode receipt:root.path("receipts")){
            int targets=0;for(String field:new String[]{"transaction_id","shared_expense_id","upi_capture_id"})
                if(receipt.hasNonNull(field))targets++;
            if(targets!=1)throw bad();
        }
        return counts;
    }
}
