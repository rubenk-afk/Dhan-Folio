package com.pennypilot.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersistentSessions {
    private final SecureRandom random = new SecureRandom();
    private final JdbcClient jdbc;
    private final JwtService jwt;
    private final AuthSessions sessions;

    public PersistentSessions(JdbcClient jdbc, JwtService jwt, AuthSessions sessions) {
        this.jdbc = jdbc;
        this.jwt = jwt;
        this.sessions = sessions;
    }

    public record Grant(UUID id, String access, String refresh, long secondsRemaining) {}
    private record Device(UUID id, long user, long expiry) {}

    private byte[] digest(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @Transactional
    public Grant issue(long user, String client) {
        return issue(user,client,false);
    }

    @Transactional
    public Grant issueVerified(long user, String client) {
        return issue(user,client,true);
    }

    private Grant issue(long user, String client, boolean mfaVerified) {
        Instant now = Instant.now();
        Instant limit = now.plus(Duration.ofDays(30));
        UUID id = UUID.randomUUID();
        sessions.open(user, id, now, limit, mfaVerified);
        return rotate(new Device(id, user, limit.getEpochSecond()), client, now);
    }

    private Grant rotate(Device device, String client, Instant now) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("UPDATE auth_sessions SET refresh_hash=:hash, device_label=:client, refreshed_at=:now WHERE id=:id")
                .param("hash", digest(secret)).param("client", client)
                .param("now", now.getEpochSecond()).param("id", device.id().toString()).update();
        long remaining = device.expiry() - now.getEpochSecond();
        String access = jwt.accessToken(device.user(), device.id(), now, now.plusSeconds(Math.min(900, remaining)));
        return new Grant(device.id(), access, secret, remaining);
    }

    @Transactional
    public Grant exchange(String token, String client, UUID expected, boolean forget) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) return null;
        byte[] hash = digest(token);
        var device = jdbc.sql("""
                SELECT id, user_id, expires_at FROM auth_sessions
                WHERE refresh_hash=:hash AND device_label=:client FOR UPDATE
                """).param("hash", hash).param("client", client)
                .query((r,n) -> new Device(UUID.fromString(r.getString(1)), r.getLong(2), r.getLong(3)))
                .optional().orElse(null);
        if (device == null) {
            // Replay ends the whole device session. Return normally so the deletion commits.
            jdbc.sql("SELECT session_id FROM spent_refresh_tokens WHERE token_hash=:hash FOR UPDATE")
                    .param("hash", hash).query(String.class).optional()
                    .ifPresent(id -> jdbc.sql("DELETE FROM auth_sessions WHERE id=:id").param("id", id).update());
            return null;
        }
        if (expected != null && !expected.equals(device.id())) return null;
        Instant now = Instant.now();
        if (forget || device.expiry() <= now.getEpochSecond()) {
            sessions.close(device.user(), device.id());
            return null;
        }
        jdbc.sql("INSERT INTO spent_refresh_tokens(token_hash,session_id) VALUES(:hash,:id)")
                .param("hash", hash).param("id", device.id().toString()).update();
        return rotate(device, client, now);
    }
}
