package com.fundadvisor.security;

import com.fundadvisor.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.Optional;

@Component
public class JwtService {
    private final AppProperties appProperties;
    private Key signingKey;

    public JwtService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @PostConstruct
    public void init() {
        byte[] secretBytes = appProperties.getJwtSecretKey().getBytes(StandardCharsets.UTF_8);
        byte[] normalized = new byte[32];
        for (int i = 0; i < normalized.length; i++) {
            normalized[i] = secretBytes[i % secretBytes.length];
        }
        this.signingKey = Keys.hmacShaKeyFor(normalized);
    }

    public String createAccessToken(String subject) {
        long expireMillis = appProperties.getAccessTokenExpireMinutes() * 60L * 1000L;
        Date now = new Date();
        Date expireAt = new Date(now.getTime() + expireMillis);
        return Jwts.builder()
                .setSubject(subject)
                .setIssuedAt(now)
                .setExpiration(expireAt)
                .signWith(signingKey, SignatureAlgorithm.HS256)
                .compact();
    }

    public Optional<String> parseSubject(String token) {
        try {
            Claims claims = Jwts.parserBuilder().setSigningKey(signingKey).build().parseClaimsJws(token).getBody();
            return Optional.ofNullable(claims.getSubject());
        } catch (Exception exception) {
            return Optional.empty();
        }
    }
}
