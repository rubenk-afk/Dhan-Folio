package com.pennypilot.service;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class SupabaseAuthClientTests {
    private final String id = UUID.randomUUID().toString();
    private final String email = "test@example.invalid";
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private HttpServer http;
    private SupabaseAuthClient client;
    private volatile String user;

    @BeforeEach void provider() throws Exception {
        http = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        http.createContext("/auth/v1/", exchange -> {
            String route = exchange.getRequestURI().toString();
            requests.add(route);
            var headers = exchange.getRequestHeaders();
            boolean requiresToken = route.contains("user") || route.contains("logout");
            boolean allowed = "sb_publishable_sample".equals(headers.getFirst("apikey"))
                    && (!requiresToken || "Bearer provider-token".equals(headers.getFirst("Authorization")));
            String result = route.endsWith("/user") ? user : "{\"access_token\":\"provider-token\"}";
            var bytes = result.getBytes(StandardCharsets.UTF_8);
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(allowed ? 200 : 401,bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        http.start();
        client = new SupabaseAuthClient("http://127.0.0.1:"+http.getAddress().getPort()+"/auth/v1/","sb_publishable_sample");
        user = """
                {"id":"%s","aud":"authenticated","email":"%s","email_confirmed_at":"2026-12-01T01:00:00Z",
                 "is_anonymous":false, "user_metadata":{"name":"Test","sub":"do-not-use"}}
                """.formatted(id,email);
    }

    @AfterEach void stop() { http.stop(0); }

    @Test void preservesGatewayPrefixAndUsesAuthenticatedUser() {
        var verified = client.password(email,"sample");
        assertEquals(id,verified.subject());
        assertEquals(List.of("/auth/v1/token?grant_type=password","/auth/v1/user","/auth/v1/logout?scope=local"),requests);
    }

    @Test void rejectsUnconfirmedWrongAccountAndAnonymousUsers() {
        String original = user;
        for (String invalid : List.of(original.replace(email,"other@example.invalid"),
                original.replace("email_confirmed_at","unknown"),original.replace("false","true"),
                original.replace("authenticated","anon"),original.replace(id,"no-id"))) {
            user = invalid;
            assertEquals(401,assertThrows(ResponseStatusException.class,()->client.verify(email,"012345"))
                    .getStatusCode().value());
            assertEquals("/auth/v1/logout?scope=local",requests.getLast());
        }
    }

    @Test void autoconfirmedSignupCannotSignIn() {
        assertEquals(503,assertThrows(ResponseStatusException.class,()->client.signup(email,"password","Student"))
                .getStatusCode().value());
        assertEquals(List.of("/auth/v1/signup","/auth/v1/logout?scope=local"),requests);
    }
}
