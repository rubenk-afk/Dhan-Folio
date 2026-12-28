package com.pennypilot.security;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

@Service
public class LoginMfa {
    private final JdbcClient jdbc;
    private final AuthenticatorService authenticator;
    private final SecureRandom random=new SecureRandom();
    public LoginMfa(JdbcClient jdbc,AuthenticatorService authenticator){this.jdbc=jdbc;this.authenticator=authenticator;}
    private static byte[] digest(String token){try{return MessageDigest.getInstance("SHA-256")
            .digest(token.getBytes(StandardCharsets.US_ASCII));}catch(Exception impossible){throw new IllegalStateException(impossible);}}
    private static void client(String value){if(value==null || !value.matches("legacy|web|android|ios"))
        throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"Invalid client");}
    @Transactional
    public Map<String,String> begin(long user,String device){client(device);
        if(!authenticator.status(user).enabled())return null;
        byte[] randomBytes=new byte[32];random.nextBytes(randomBytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        jdbc.sql("DELETE FROM login_mfa_challenges WHERE user_id=:user OR expires_at<=:now")
                .param("user",user).param("now",Instant.now().getEpochSecond()).update();
        jdbc.sql("INSERT INTO login_mfa_challenges(token_hash,user_id,client,expires_at) VALUES(:hash,:user,:client,:expiry)")
                .param("hash",digest(token)).param("user",user).param("client",device)
                .param("expiry",Instant.now().getEpochSecond()+300).update();
        return Map.of("requiresAuthenticator","true","mfaToken",token);
    }
    @Transactional
    public Result complete(String token,String code){
        if(token==null || !token.matches("[A-Za-z0-9_-]{43}"))return null;
        var row=jdbc.sql("SELECT user_id,client,expires_at FROM login_mfa_challenges WHERE token_hash=:hash FOR UPDATE")
                .param("hash",digest(token)).query((r,n)->new Challenge(r.getLong(1),r.getString(2),r.getLong(3)))
                .optional().orElse(null);
        if(row==null || row.expiry()<=Instant.now().getEpochSecond())return null;
        if(!authenticator.verifyLogin(row.user(),code))return null;
        jdbc.sql("DELETE FROM login_mfa_challenges WHERE token_hash=:hash").param("hash",digest(token)).update();
        return new Result(row.user(),row.client());
    }
    private record Challenge(long user,String client,long expiry){}
    public record Result(long user,String client){}
}
