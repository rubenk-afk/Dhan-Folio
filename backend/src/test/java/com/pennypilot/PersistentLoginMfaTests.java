package com.pennypilot;

import com.pennypilot.entity.User;
import com.pennypilot.repository.UserRepository;
import com.pennypilot.security.JwtService;
import com.pennypilot.security.PersistentSessions;
import com.pennypilot.service.SupabaseAuthClient;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@TestPropertySource(properties={"app.auth.persistent=true","app.lesson.web=true"})
class PersistentLoginMfaTests extends MySqlIntegrationTest {
    @Value("${local.server.port}") int port;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired PersistentSessions sessions;
    @Autowired PasswordEncoder encoder;
    @MockitoBean SupabaseAuthClient provider;
    static final JsonMapper json=JsonMapper.builder().build();
    final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    HttpResponse<String> post(String path,String body,String bearer) throws Exception {
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path))
                .header("Content-Type","application/json").header("X-Folio-Client","web");
        if(bearer!=null)request.header("Authorization","Bearer "+bearer);
        return http.send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
    }
    @Test void providerProofCannotOpenPersistentSessionBeforeAuthenticator() throws Exception {
        String email=UUID.randomUUID()+"@example.invalid",subject=UUID.randomUUID().toString();
        User user=new User("Demo",email,encoder.encode("Test-only-Password1!"));
        user.bindSupabase("https://test.example.invalid/auth/v1",subject);user=users.save(user);
        long userId=user.getId();String prior=jwt.generateToken(userId);
        var reauth=post("/api/security/reauth","{\"password\":\"Test-only-Password1!\"}",prior);
        assertEquals(200,reauth.statusCode());
        String secret=json.readTree(post("/api/security/totp/start","{}",prior).body()).get("secret").asText();
        String code=SecurityIntegrationTests.authenticatorCode(secret);
        var enrolled=post("/api/security/totp/confirm","{\"code\":\""+code+"\"}",prior);
        assertEquals(200,enrolled.statusCode());
        String recovery=json.readTree(enrolled.body()).get("recoveryCodes").get(0).asText();
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->sessions.issue(userId,"web"));
        when(provider.verify(email,"012345")).thenReturn(new SupabaseAuthClient.Identity("https://test.example.invalid/auth/v1",subject,email,"Demo"));
        var primary=post("/api/auth/supabase/verify",json.writeValueAsString(Map.of("email",email,"code","012345")),null);
        assertEquals(200,primary.statusCode());assertFalse(primary.body().contains("accessToken"));
        assertTrue(primary.headers().firstValue("Set-Cookie").isEmpty());
        String challenge=json.readTree(primary.body()).get("mfaToken").asText();
        var invalid=post("/api/auth/mfa",json.writeValueAsString(Map.of("mfaToken",challenge,"code","99999999")),null);
        assertEquals(403,invalid.statusCode());assertTrue(invalid.headers().firstValue("Set-Cookie").isEmpty());
        var complete=post("/api/auth/mfa",json.writeValueAsString(Map.of("mfaToken",challenge,"code",recovery)),null);
        assertEquals(200,complete.statusCode());assertTrue(complete.headers().firstValue("Set-Cookie").isPresent());
        assertNotNull(json.readTree(complete.body()).get("accessToken"));
        assertEquals(403,post("/api/auth/mfa",json.writeValueAsString(Map.of("mfaToken",challenge,"code",recovery)),null).statusCode());
    }
}
