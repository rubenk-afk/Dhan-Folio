package com.pennypilot.controller;

import com.pennypilot.security.PersistentSessions;
import com.pennypilot.security.PersistentSessions.Grant;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class SessionController {
    private final PersistentSessions sessions;
    private final boolean localWeb;
    final boolean enabled;

    public SessionController(PersistentSessions sessions, @Value("${app.lesson.web:false}") boolean localWeb,
                             @Value("${app.auth.persistent:false}") boolean enabled) {
        this.sessions = sessions;
        this.localWeb = localWeb;
        this.enabled = enabled;
    }

    record Input(String refreshToken, UUID sessionId) {}

    void check(String client) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (client == null || !client.matches("web|android|ios"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private void cookie(HttpServletResponse response, String value, long age) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from("folio_refresh", value)
                .path("/api/auth").httpOnly(true).secure(!localWeb).sameSite("Strict").maxAge(age).build().toString());
    }

    Map<String,String> issue(long user, String client, HttpServletResponse response) {
        return deliver(sessions.issue(user, client), client, response);
    }
    Map<String,String> issueVerified(long user, String client, HttpServletResponse response) {
        check(client);
        return deliver(sessions.issueVerified(user, client), client, response);
    }

    private Map<String,String> deliver(Grant grant, String client, HttpServletResponse response) {
        if (grant == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        if ("web".equals(client)) {
            cookie(response, grant.refresh(), grant.secondsRemaining());
            return Map.of("accessToken", grant.access(), "sessionId", grant.id().toString(), "tokenType", "Bearer");
        }
        return Map.of("accessToken", grant.access(), "sessionId", grant.id().toString(), "tokenType", "Bearer",
                "refreshToken", grant.refresh());
    }

    @PostMapping("/api/auth/refresh")
    public Map<String,String> refresh(@RequestHeader("X-Folio-Client") String client,
            @CookieValue(name="folio_refresh", required=false) String cookie, @RequestBody Input input,
            HttpServletResponse response) {
        check(client);
        return deliver(sessions.exchange("web".equals(client) ? cookie : input.refreshToken(), client,
                input.sessionId(), false), client, response);
    }

    @PostMapping("/api/auth/forget")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forget(@RequestHeader("X-Folio-Client") String client,
            @CookieValue(name="folio_refresh", required=false) String cookie, @RequestBody Input input,
            HttpServletResponse response) {
        check(client);
        sessions.exchange("web".equals(client) ? cookie : input.refreshToken(), client, null, true);
        if ("web".equals(client)) cookie(response, "", 0);
    }
}
