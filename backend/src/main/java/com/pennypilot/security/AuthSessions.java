package com.pennypilot.security;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class AuthSessions {
    private final JdbcClient jdbc;

    public AuthSessions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Session(String id, Instant issuedAt, Instant expiresAt, boolean current, String deviceLabel, Instant lastUsedAt) {}

    @Transactional
    public void open(long userId, UUID id, Instant issuedAt, Instant expiresAt) {
        open(userId,id,issuedAt,expiresAt,false);
    }

    @Transactional
    public void open(long userId, UUID id, Instant issuedAt, Instant expiresAt, boolean mfaVerified) {
        // Serialize enrollment and session creation for this user.
        jdbc.sql("SELECT id FROM users WHERE id=:user FOR UPDATE").param("user",userId)
                .query(Long.class).single();
        if (!mfaVerified && jdbc.sql("SELECT user_id FROM user_authenticators WHERE user_id=:user AND enabled=1")
                .param("user",userId).query(Long.class).optional().isPresent())
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,"Authenticator challenge required");
        var expired = jdbc.sql("SELECT id FROM auth_sessions WHERE expires_at <= :now ORDER BY expires_at, id LIMIT 100")
                .param("now", issuedAt.getEpochSecond()).query(String.class).list();
        if (!expired.isEmpty()) jdbc.sql("DELETE FROM auth_sessions WHERE id IN (:expired)").param("expired", expired).update();
        jdbc.sql("INSERT INTO auth_sessions (id, user_id, issued_at, expires_at) VALUES (:id, :userId, :issued, :expires)")
                .param("id", id.toString()).param("userId", userId)
                .param("issued", issuedAt.getEpochSecond()).param("expires", expiresAt.getEpochSecond()).update();
    }

    boolean active(long userId, UUID id) {
        return jdbc.sql("SELECT id FROM auth_sessions WHERE id = :id AND user_id = :userId AND expires_at > :now")
                .param("id", id.toString()).param("userId", userId).param("now", Instant.now().getEpochSecond())
                .query(String.class).optional().isPresent();
    }

    public List<Session> list(long userId, UUID current) {
        return jdbc.sql("SELECT id, issued_at, expires_at, device_label, COALESCE(refreshed_at, issued_at) FROM auth_sessions WHERE user_id = :userId AND expires_at > :now ORDER BY issued_at DESC")
                .param("userId", userId).param("now", Instant.now().getEpochSecond())
                .query((row, index) -> new Session(row.getString(1), Instant.ofEpochSecond(row.getLong(2)),
                        Instant.ofEpochSecond(row.getLong(3)), current.toString().equals(row.getString(1)), row.getString(4), Instant.ofEpochSecond(row.getLong(5))))
                .list();
    }

    public void close(long userId, UUID id) {
        jdbc.sql("DELETE FROM auth_sessions WHERE id = :id AND user_id = :userId")
                .param("id", id.toString()).param("userId", userId).update();
    }

    public void closeAll(long userId) {
        jdbc.sql("DELETE FROM auth_sessions WHERE user_id = :userId").param("userId", userId).update();
    }
}
