package com.suaoficina.auth;

import com.suaoficina.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class JwtService {

    private final Clock clock;

    @Value("${jwt.secret}")
    private String secretKey;

    @Value("${jwt.expiration}")
    private long jwtExpiration;

    @Value("${jwt.refresh-expiration}")
    private long refreshExpiration;

    private static final String CLAIM_TYPE = "type";
    private static final String CLAIM_TOKEN_VERSION = "tokenVersion";
    private static final String TOKEN_TYPE_ACCESS = "access";
    private static final String TOKEN_TYPE_REFRESH = "refresh";

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    public String generateToken(User user) {
        return buildToken(user, TOKEN_TYPE_ACCESS, jwtExpiration);
    }

    public String generateRefreshToken(User user) {
        return buildToken(user, TOKEN_TYPE_REFRESH, refreshExpiration);
    }

    public String generateChallengeToken(User user) {
        return buildToken(user, "2fa", 300000);
    }

    private String buildToken(User user, String type, long expiration) {
        Map<String, Object> claims = Map.of(CLAIM_TYPE, type, CLAIM_TOKEN_VERSION, user.getTokenVersion());
        var builder = Jwts.builder()
                .claims(claims)
                .subject(user.getUsername())
                .issuedAt(Date.from(clock.instant()))
                .expiration(Date.from(clock.instant().plusMillis(expiration)))
                .signWith(getSignInKey(), Jwts.SIG.HS256);
        if ("2fa".equals(type)) {
            builder.claim("userId", user.getId()).id(UUID.randomUUID().toString());
        }
        if (TOKEN_TYPE_REFRESH.equals(type)) {
            builder.id(UUID.randomUUID().toString());
        }
        return builder.compact();
    }

    public boolean isTokenValid(String token, User user, String type) {
        final String username = extractUsername(token);
        return user.getUsername().equals(username) && !isTokenExpired(token)
                && user.isEnabled()
                && type.equals(extractClaim(token, claims -> claims.get(CLAIM_TYPE, String.class)))
                && Integer.valueOf(user.getTokenVersion()).equals(extractTokenVersion(token));
    }

    private Integer extractTokenVersion(String token) {
        Integer version = extractClaim(token, claims -> claims.get(CLAIM_TOKEN_VERSION, Integer.class));
        return version;
    }

    private boolean isTokenExpired(String token) {
        Date expiration = extractExpiration(token);
        return expiration == null || !expiration.after(Date.from(clock.instant()));
    }

    private Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSignInKey())
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private SecretKey getSignInKey() {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public long getJwtExpiration() {
        return jwtExpiration;
    }

    public String getTypeAccess() {
        return TOKEN_TYPE_ACCESS;
    }

    public String getTypeRefresh() {
        return TOKEN_TYPE_REFRESH;
    }
}
