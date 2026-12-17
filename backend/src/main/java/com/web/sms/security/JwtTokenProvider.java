package com.web.sms.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

@Component
public class JwtTokenProvider {

    private final String secret;
    private final long expiration;

    public JwtTokenProvider(@Value("${jwt.secret}") String secret,
                            @Value("${jwt.expiration}") long expiration) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("jwt.secret must contain at least 32 UTF-8 bytes");
        }
        if (expiration <= 0) {
            throw new IllegalArgumentException("jwt.expiration must be greater than zero");
        }
        this.secret = secret;
        this.expiration = expiration;
    }

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(UserPrincipal user) {
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("purpose", "ACCESS")
                .claim("role", user.getRole().name())
                .claim("name", user.getName())
                .claim("id", user.getId())
                .claim("sessionVersion", user.getSessionVersion())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(getSigningKey())
                .compact();
    }

    public String getLoginIdFromToken(String token) {
        return getClaims(token).getSubject();
    }

    public String getRoleFromToken(String token) {
        return getClaims(token).get("role", String.class);
    }

    public boolean validateToken(String token) {
        try {
            return "ACCESS".equals(getClaims(token).get("purpose", String.class));
        } catch (Exception ex) {
            return false;
        }
    }

    /** Short lived, purpose-bound token used only between OTP verification steps. */
    public Claims getAccessClaims(String token) {
        Claims claims=getClaims(token);
        if(!"ACCESS".equals(claims.get("purpose",String.class)))throw new IllegalArgumentException("Access token required");
        return claims;
    }

    /** Short lived, purpose-bound token used only between OTP verification steps. */
    public String generateVerificationToken(String subject, String purpose, Map<String, Object> claims, long lifetimeMillis) {
        return Jwts.builder().subject(subject).claims(claims).claim("purpose", purpose)
                .issuedAt(new Date()).expiration(new Date(System.currentTimeMillis() + lifetimeMillis))
                .signWith(getSigningKey()).compact();
    }

    public Claims getVerifiedClaims(String token, String expectedPurpose) {
        Claims claims = getClaims(token);
        if (!expectedPurpose.equals(claims.get("purpose", String.class))) {
            throw new IllegalArgumentException("Invalid verification token purpose");
        }
        return claims;
    }

    private Claims getClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
