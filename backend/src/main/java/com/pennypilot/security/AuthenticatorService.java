package com.pennypilot.security;

import com.pennypilot.entity.User;
import com.pennypilot.repository.UserRepository;
import com.pennypilot.service.SupabaseAuthClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
public class AuthenticatorService {
    private final JdbcClient jdbc;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final SupabaseAuthClient supabase;
    private final byte[] key;
    private final SecureRandom random=new SecureRandom();
    public AuthenticatorService(JdbcClient jdbc,UserRepository users,PasswordEncoder passwords,
            SupabaseAuthClient supabase,@Value("${app.totp.key:}") String configured){
        this.jdbc=jdbc;this.users=users;this.passwords=passwords;this.supabase=supabase;
        byte[] decoded;
        try{decoded=configured.isBlank()?null:Base64.getDecoder().decode(configured);}catch(IllegalArgumentException invalid){decoded=null;}
        key=decoded!=null && decoded.length==32?decoded:null;
    }
    private static ResponseStatusException error(HttpStatus code,String message){return new ResponseStatusException(code,message);}
    private void configured(){if(key==null)throw error(HttpStatus.SERVICE_UNAVAILABLE,"Authenticator encryption key is not configured");}
    private static LocalDateTime now(){return LocalDateTime.ofInstant(Instant.now(),ZoneOffset.UTC);}
    public record Start(String secret,String uri) {}
    public record Status(boolean enabled,boolean pending) {}
    public record Event(String kind,Instant createdAt) {}
    private record State(byte[] secret,byte[] pending,boolean enabled,long lastCounter,int failures,long blockedUntil) {}
    private void lockUser(long user){
        jdbc.sql("SELECT id FROM users WHERE id=:id FOR UPDATE").param("id",user).query(Long.class)
                .optional().orElseThrow(()->error(HttpStatus.UNAUTHORIZED,"User not found"));
        jdbc.sql("INSERT IGNORE INTO user_authenticators(user_id) VALUES(:id)").param("id",user).update();
    }
    private State state(long user){return jdbc.sql("""
            SELECT secret_cipher,pending_cipher,enabled,last_counter,failed_attempts,blocked_until
            FROM user_authenticators WHERE user_id=:id FOR UPDATE
            """).param("id",user).query((r,n)->new State(r.getBytes(1),r.getBytes(2),r.getBoolean(3),
            r.getLong(4),r.getInt(5),r.getLong(6))).single();}
    private void event(long user,UUID session,String kind){jdbc.sql("""
            INSERT INTO security_events(user_id,session_id,kind,created_at) VALUES(:user,:session,:kind,:created)
            """).param("user",user).param("session",session==null?null:session.toString())
            .param("kind",kind).param("created",now()).update();}
    public void sessionRevoked(long user,UUID current){event(user,current,"SESSION_REVOKED");}
    private void markRecent(long user,UUID session){
        int changed=jdbc.sql("UPDATE auth_sessions SET recent_auth_until=:until WHERE id=:id AND user_id=:user AND expires_at>:now")
                .param("until",Instant.now().getEpochSecond()+300).param("id",session.toString()).param("user",user)
                .param("now",Instant.now().getEpochSecond()).update();
        if(changed!=1)throw error(HttpStatus.UNAUTHORIZED,"Active device session required");
    }
    public void requireRecent(long user,UUID session){
        if(session==null || jdbc.sql("SELECT id FROM auth_sessions WHERE id=:id AND user_id=:user AND recent_auth_until>:now")
                .param("id",session.toString()).param("user",user).param("now",Instant.now().getEpochSecond())
                .query(String.class).optional().isEmpty())throw error(HttpStatus.FORBIDDEN,"Verify a recent password or authenticator code first");
    }
    private byte[] encrypt(byte[] plain){
        configured();try{byte[] iv=new byte[12];random.nextBytes(iv);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));
            byte[] result=c.doFinal(plain);return ByteBuffer.allocate(iv.length+result.length).put(iv).put(result).array();
        }catch(Exception e){throw new IllegalStateException("Authenticator encryption failed",e);}
    }
    private byte[] decrypt(byte[] saved){
        configured();try{ByteBuffer b=ByteBuffer.wrap(saved);byte[] iv=new byte[12],cipher=new byte[b.remaining()-12];
            b.get(iv).get(cipher);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));return c.doFinal(cipher);
        }catch(Exception e){throw new IllegalStateException("Authenticator key or encrypted data unavailable",e);}
    }
    private static final String ALPHABET="ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static String base32(byte[] bytes){StringBuilder out=new StringBuilder();int buffer=0,bits=0;
        for(byte value:bytes){buffer=(buffer<<8)|(value&255);bits+=8;while(bits>=5){out.append(ALPHABET.charAt((buffer>>(bits-5))&31));bits-=5;}}
        if(bits>0)out.append(ALPHABET.charAt((buffer<<(5-bits))&31));return out.toString();}
    private static int totp(byte[] secret,long counter){try{Mac mac=Mac.getInstance("HmacSHA1");mac.init(new SecretKeySpec(secret,"HmacSHA1"));
        byte[] hash=mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array());int offset=hash[19]&15;
        int value=((hash[offset]&127)<<24)|((hash[offset+1]&255)<<16)|((hash[offset+2]&255)<<8)|(hash[offset+3]&255);
        return value%1_000_000;
    }catch(Exception e){throw new IllegalStateException(e);}}
    static boolean matches(byte[] secret,String code,long step,long after){
        if(code==null || !code.matches("[0-9]{6}"))return false;
        int supplied=Integer.parseInt(code);for(long candidate=step-1;candidate<=step+1;candidate++)
            if(candidate>after && candidate>=0 && totp(secret,candidate)==supplied)return true;
        return false;
    }
    private static long counter(byte[] secret,String code,long step,long after){
        if(code==null || !code.matches("[0-9]{6}"))return -1;
        int supplied=Integer.parseInt(code);for(long candidate=step-1;candidate<=step+1;candidate++)
            if(candidate>after && candidate>=0 && totp(secret,candidate)==supplied)return candidate;
        return -1;
    }
    private static byte[] digest(long user,String code){try{MessageDigest md=MessageDigest.getInstance("SHA-256");
        md.update(ByteBuffer.allocate(8).putLong(user).array());return md.digest(code.getBytes(StandardCharsets.US_ASCII));
    }catch(Exception e){throw new IllegalStateException(e);}}
    private void failed(long user,State state){int next=state.failures()+1;long until=next>=5?Instant.now().getEpochSecond()+300:0;
        jdbc.sql("UPDATE user_authenticators SET failed_attempts=:count,blocked_until=:until WHERE user_id=:user")
            .param("count",next>=5?0:next).param("until",until).param("user",user).update();}
    @Transactional
    public boolean reauthenticate(long user,UUID session,String password){
        if(password==null || password.isBlank())return false;
        lockUser(user);State state=state(user);
        if(state.blockedUntil()>Instant.now().getEpochSecond())return false;
        User identity=users.findById(user).orElseThrow();boolean valid=false;
        if(identity.getPasswordHash()!=null)valid=passwords.matches(password,identity.getPasswordHash());
        else if(identity.getSupabaseSubject()!=null && identity.getEmail()!=null){
            try{var proof=supabase.password(identity.getEmail(),password);
                valid=identity.getSupabaseSubject().equals(proof.subject()) && identity.getSupabaseIssuer().equals(proof.issuer());
            }catch(ResponseStatusException invalid){if(invalid.getStatusCode().value()>=500)throw invalid;}
        }
        if(!valid){failed(user,state);event(user,session,"REAUTH_FAILED");return false;}
        if(!state.enabled())jdbc.sql("UPDATE user_authenticators SET failed_attempts=0,blocked_until=0 WHERE user_id=:user").param("user",user).update();
        // Password proof alone cannot bypass an enrolled authenticator.
        if(!state.enabled())markRecent(user,session);
        event(user,session,"REAUTH_SUCCESS");return true;
    }
    @Transactional
    public Start start(long user,UUID session){configured();requireRecent(user,session);lockUser(user);State state=state(user);
        if(state.enabled())throw error(HttpStatus.CONFLICT,"Authenticator is already enabled");
        byte[] secret=new byte[20];random.nextBytes(secret);String encoded=base32(secret);
        jdbc.sql("UPDATE user_authenticators SET pending_cipher=:cipher WHERE user_id=:user")
            .param("cipher",encrypt(secret)).param("user",user).update();
        String email=users.findById(user).orElseThrow().getEmail();
        String uri="otpauth://totp/Dhan%20Folio:"+URLEncoder.encode(email==null?"account":email,StandardCharsets.UTF_8)
                +"?secret="+encoded+"&issuer=Dhan%20Folio&algorithm=SHA1&digits=6&period=30";
        event(user,session,"TOTP_STARTED");return new Start(encoded,uri);
    }
    @Transactional
    public List<String> confirm(long user,UUID session,String code){configured();requireRecent(user,session);lockUser(user);State state=state(user);
        if(state.pending()==null || state.enabled())throw error(HttpStatus.CONFLICT,"No pending authenticator enrollment");
        if(state.blockedUntil()>Instant.now().getEpochSecond())return null;
        long matched=counter(decrypt(state.pending()),code,Instant.now().getEpochSecond()/30,-1);
        if(matched<0){failed(user,state);event(user,session,"TOTP_FAILED");return null;}
        jdbc.sql("UPDATE user_authenticators SET secret_cipher=pending_cipher,pending_cipher=NULL,enabled=1,last_counter=:counter,failed_attempts=0,blocked_until=0 WHERE user_id=:user")
                .param("counter",matched).param("user",user).update();
        jdbc.sql("UPDATE auth_sessions SET recent_auth_until=0 WHERE user_id=:user").param("user",user).update();
        jdbc.sql("DELETE FROM auth_sessions WHERE user_id=:user AND id<>:current")
                .param("user",user).param("current",session.toString()).update();
        List<String> codes=new ArrayList<>();for(int i=0;i<8;i++){byte[] bytes=new byte[16];random.nextBytes(bytes);
            String recovery=java.util.HexFormat.of().formatHex(bytes).toUpperCase();codes.add(recovery);
            jdbc.sql("INSERT INTO authenticator_recovery_codes(user_id,code_hash) VALUES(:user,:hash)")
                    .param("user",user).param("hash",digest(user,recovery)).update();}
        event(user,session,"TOTP_ENABLED");return codes;
    }
    @Transactional
    public boolean verify(long user,UUID session,String code){configured();lockUser(user);State state=state(user);
        if(!state.enabled() || state.blockedUntil()>Instant.now().getEpochSecond())return false;
        long matched=counter(decrypt(state.secret()),code,Instant.now().getEpochSecond()/30,state.lastCounter());
        boolean recovery=false;
        if(matched<0 && code!=null && code.matches("[0-9A-Fa-f]{32}")){
            int used=jdbc.sql("DELETE FROM authenticator_recovery_codes WHERE user_id=:user AND code_hash=:hash")
                    .param("user",user).param("hash",digest(user,code.toUpperCase())).update();recovery=used==1;
        }
        if(matched<0 && !recovery){failed(user,state);event(user,session,"TOTP_FAILED");return false;}
        jdbc.sql("UPDATE user_authenticators SET last_counter=:counter,failed_attempts=0,blocked_until=0 WHERE user_id=:user")
                .param("counter",matched<0?state.lastCounter():matched).param("user",user).update();
        markRecent(user,session);event(user,session,recovery?"RECOVERY_USED":"TOTP_VERIFIED");return true;
    }
    @Transactional
    public boolean verifyLogin(long user,String code){configured();lockUser(user);State state=state(user);
        if(!state.enabled() || state.blockedUntil()>Instant.now().getEpochSecond())return false;
        long matched=counter(decrypt(state.secret()),code,Instant.now().getEpochSecond()/30,state.lastCounter());
        boolean recovery=false;
        if(matched<0 && code!=null && code.matches("[0-9A-Fa-f]{32}"))
            recovery=jdbc.sql("DELETE FROM authenticator_recovery_codes WHERE user_id=:user AND code_hash=:hash")
                    .param("user",user).param("hash",digest(user,code.toUpperCase())).update()==1;
        if(matched<0 && !recovery){failed(user,state);event(user,null,"LOGIN_MFA_FAILED");return false;}
        jdbc.sql("UPDATE user_authenticators SET last_counter=:counter,failed_attempts=0,blocked_until=0 WHERE user_id=:user")
                .param("counter",matched<0?state.lastCounter():matched).param("user",user).update();
        event(user,null,recovery?"LOGIN_RECOVERY_USED":"LOGIN_MFA_VERIFIED");return true;
    }
    @Transactional
    public void disable(long user,UUID session){requireRecent(user,session);lockUser(user);
        jdbc.sql("DELETE FROM authenticator_recovery_codes WHERE user_id=:user").param("user",user).update();
        jdbc.sql("UPDATE user_authenticators SET secret_cipher=NULL,pending_cipher=NULL,enabled=0,last_counter=-1 WHERE user_id=:user")
                .param("user",user).update();event(user,session,"TOTP_DISABLED");
    }
    public Status status(long user){return jdbc.sql("SELECT enabled,pending_cipher IS NOT NULL FROM user_authenticators WHERE user_id=:user")
            .param("user",user).query((r,n)->new Status(r.getBoolean(1),r.getBoolean(2))).optional().orElse(new Status(false,false));}
    public List<Event> events(long user){return jdbc.sql("SELECT kind,created_at FROM security_events WHERE user_id=:user ORDER BY id DESC LIMIT 100")
            .param("user",user).query((r,n)->new Event(r.getString(1),r.getObject(2,LocalDateTime.class).toInstant(ZoneOffset.UTC))).list();}
}
