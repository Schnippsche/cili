package de.toengi.cili.security;

import de.toengi.cili.config.JwtConfig;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    static final String CLAIM_TYPE = "typ";
    static final String TYPE_MEDIA = "media";
    static final String CLAIM_RESOURCE_ID = "rid";

    private final JwtConfig jwtConfig;

    public String generateAccessToken(CiliUserDetails userDetails) {
        return generateToken(userDetails, jwtConfig.getAccessTokenExpiry());
    }

    public String generateJobToken(CiliUserDetails userDetails, long expiryMs) {
        return generateToken(userDetails, expiryMs);
    }

    private String generateToken(CiliUserDetails userDetails, long expiryMs) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(userDetails.getUsername())
                .claim("userId", userDetails.getUserId())
                .claim("role", userDetails.getRole().name())
                .issuedAt(new Date(now))
                .expiration(new Date(now + expiryMs))
                .signWith(jwtConfig.getSecretKey())
                .compact();
    }

    /**
     * Langlebiger Token für die URL eines &lt;video&gt;-Elements. Er authentifiziert nur Abrufe
     * genau dieser Resource (siehe {@link JwtAuthenticationFilter}) — der Browser setzt bei
     * jeder Range-Anfrage dieselbe URL ab, ein 15-Minuten-Access-Token liefe mitten im Film ab.
     * Die Berechtigungsprüfung (@PreAuthorize) läuft weiterhin bei jeder Anfrage.
     */
    public String generateMediaToken(CiliUserDetails userDetails, long resourceId) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(userDetails.getUsername())
                .claim("userId", userDetails.getUserId())
                .claim(CLAIM_TYPE, TYPE_MEDIA)
                .claim(CLAIM_RESOURCE_ID, resourceId)
                .issuedAt(new Date(now))
                .expiration(new Date(now + jwtConfig.getMediaTokenExpiry()))
                .signWith(jwtConfig.getSecretKey())
                .compact();
    }

    public long getMediaTokenExpiryMs() {
        return jwtConfig.getMediaTokenExpiry();
    }

    /** Liefert die Claims eines gültigen Tokens, sonst {@code null}. */
    public Claims parseValidClaims(String token) {
        try {
            return parseClaims(token);
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    public static boolean isMediaToken(Claims claims) {
        return TYPE_MEDIA.equals(claims.get(CLAIM_TYPE, String.class));
    }

    public static Long mediaResourceId(Claims claims) {
        Number rid = claims.get(CLAIM_RESOURCE_ID, Number.class);
        return rid != null ? rid.longValue() : null;
    }

    public String generateRefreshTokenRaw() {
        return UUID.randomUUID().toString();
    }

    public String getUsernameFromToken(String token) {
        return parseClaims(token).getSubject();
    }

    /**
     * true für gültige, vollwertige Tokens. Media-Tokens zählen hier nicht — sie werden nur vom
     * {@link JwtAuthenticationFilter} für die zugehörige Resource akzeptiert.
     */
    public boolean isTokenValid(String token) {
        Claims claims = parseValidClaims(token);
        return claims != null && !isMediaToken(claims);
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(jwtConfig.getSecretKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
