package com.pennypilot;

import com.pennypilot.entity.User;
import com.pennypilot.repository.UserRepository;
import com.pennypilot.security.JwtService;
import com.pennypilot.service.SupabaseAuthClient;
import com.pennypilot.service.SupabaseAuthClient.Identity;
import java.net.URI;
import java.net.http.*;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SupabaseIntegrationTests extends MySqlIntegrationTest {
    @Value("${local.server.port}") int port;
    @MockitoBean SupabaseAuthClient provider;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired JsonMapper json;
    final HttpClient http = HttpClient.newHttpClient();
    final String email = UUID.randomUUID()+"@example.invalid";
    final String id = UUID.randomUUID().toString();
    final Identity person = new Identity("https://test.example.invalid/auth/v1", id, email, "Student");
    final Map<String,String> proof = Map.of("email",email,"code","012345");
    final Map<String,String> credentials = Map.of("email",email,"password","sample-password");

    HttpResponse<String> post(String path, Object payload, String token) throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/"+path))
                .header("Content-Type","application/json");
        if (token!=null) req.header("Authorization","Bearer "+token);
        return http.send(req.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> submit(String action, Object body) throws Exception {
        return post("auth/supabase/"+action,body,null);
    }

    long owner(HttpResponse<String> result) throws Exception {
        assertEquals(200,result.statusCode());
        var session = json.readTree(result.body());
        assertEquals(2,session.size());
        var me = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/auth/me"))
                .header("Authorization","Bearer "+session.path("accessToken").asText()).GET().build();
        var response = http.send(me,HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode());
        return json.readTree(response.body()).path("id").asLong();
    }

    @Test void registrationCreatesNothingUntilAValidCodeAndDoesNotStorePassword() throws Exception {
        assertEquals(204,submit("signup",Map.of("name","Student","email",email.toUpperCase(java.util.Locale.ROOT),
                "password","sample-password")).statusCode());
        verify(provider).signup(email,"sample-password","Student");
        assertEquals(204,submit("resend",Map.of("email",email)).statusCode());
        verify(provider).resend(email);
        assertEquals(204,submit("otp",Map.of("email",email)).statusCode());
        verify(provider).sendCode(email,false);
        assertEquals(400,submit("verify",Map.of("email",email,"code","12x345")).statusCode());
        when(provider.password(email,"sample-password")).thenReturn(person);
        assertEquals(401,submit("login",credentials).statusCode());
        when(provider.verify(email,"012345")).thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED))
                .thenReturn(person);
        assertEquals(401,submit("verify",proof).statusCode());
        assertTrue(users.findByEmailIgnoreCase(email).isEmpty());
        long uid = owner(submit("verify",proof));
        var created = users.findById(uid).orElseThrow();
        assertNull(created.getPasswordHash());
        assertEquals(id,created.getSupabaseSubject());
        assertEquals(uid,owner(submit("login",credentials)));
        assertEquals(uid,owner(submit("verify",proof)));
    }

    @Test void sameEmailRequiresExplicitLinkAndNeverSwitchesSubjectOrIssuer() throws Exception {
        User existing = users.save(new User("Existing",email,"test-only"));
        var session = jwt.generateToken(existing.getId());
        when(provider.verify(email,"012345")).thenReturn(person);
        assertEquals(409,submit("verify",proof).statusCode());
        assertEquals(401,post("profile/supabase/start",Map.of(),null).statusCode());
        assertEquals(401,post("profile/supabase/link",proof,null).statusCode());
        assertEquals(204,post("profile/supabase/start",Map.of("email","wrong@example.invalid"),session).statusCode());
        verify(provider).sendCode(email,true);
        assertEquals(204,post("profile/supabase/link",Map.of("code","012345"),session).statusCode());
        assertEquals(existing.getId().longValue(), owner(submit("verify",proof)));
        assertEquals("test-only",users.findById(existing.getId()).orElseThrow().getPasswordHash());
        when(provider.verify(email,"012345")).thenReturn(
                new Identity(person.issuer(),UUID.randomUUID().toString(),email,"Somebody"),
                new Identity("https://other.example.invalid/auth/v1",id,email,"Somebody"));
        assertEquals(409,submit("verify",proof).statusCode());
        assertEquals(409,submit("verify",proof).statusCode());
    }

    @Test void missingConfigurationAndInsecureRemoteUrlsFailClosed() {
        var disabled = new SupabaseAuthClient("","");
        assertEquals(503,assertThrows(ResponseStatusException.class,()->disabled.sendCode(email,false))
                .getStatusCode().value());
        assertThrows(IllegalArgumentException.class,()->new SupabaseAuthClient("http://example.invalid","sb_publishable_test"));
        assertThrows(IllegalArgumentException.class,()->new SupabaseAuthClient("https://example.invalid","sb_secret_test"));
    }
}
