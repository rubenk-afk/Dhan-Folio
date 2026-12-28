
package com.pennypilot.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final AuthSessions sessions;

    public JwtService(@Value("${app.jwt.secret}") String secret, AuthSessions sessions) {
        this.sessions = sessions;
        byte[] keyBytes = Decoders.BASE64.decode(secret);
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateToken(Long userId) {
        return generateToken(userId,false);
    }

    public String generateVerifiedToken(Long userId) {
        return generateToken(userId,true);
    }

    private String generateToken(Long userId, boolean mfaVerified) {

        Instant now = Instant.now();

        UUID sessionId = UUID.randomUUID();
        Instant expiry = now.plus(Duration.ofMinutes(15));
        sessions.open(userId, sessionId, now, expiry, mfaVerified);
        return accessToken(userId, sessionId, now, expiry);
    }

    String accessToken(Long userId, UUID sessionId, Instant now, Instant expiry) {
        return Jwts.builder()
                .id(sessionId.toString())
                .subject(userId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }


    record Identity(Long userId, UUID sessionId) {}

    Identity authenticate(String token) {

        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        if (claims.getExpiration() == null || claims.getId() == null) {
            throw new IllegalArgumentException(
                    "Session information is missing"
            );
        }

        var userId = Long.parseLong(claims.getSubject());
        var sessionId = UUID.fromString(claims.getId());
        if (!sessions.active(userId, sessionId)) throw new IllegalArgumentException("Session ended");
        return new Identity(userId, sessionId);
    }

    public record GoogleChallenge(String id, Instant expiry) {}

    public String googleChallenge(Long userId) {
        return Jwts.builder().id(UUID.randomUUID().toString())
                .issuer("dhan-folio-google-challenge").claim("owner", userId == null ? "signin" : userId.toString())
                .expiration(Date.from(Instant.now().plus(Duration.ofMinutes(5))))
                .signWith(signingKey, Jwts.SIG.HS256).compact();
    }

    public GoogleChallenge verifyGoogleChallenge(String nonce, Long userId) {
        try {
            var claim = Jwts.parser().verifyWith(signingKey).requireIssuer("dhan-folio-google-challenge")
                    .require("owner", userId == null ? "signin" : userId.toString()).build()
                    .parseSignedClaims(nonce).getPayload();
            return new GoogleChallenge(UUID.fromString(claim.getId()).toString(), claim.getExpiration().toInstant());
        } catch (JwtException | IllegalArgumentException failure) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google sign-in challenge expired or is invalid");
        }
    }
}
