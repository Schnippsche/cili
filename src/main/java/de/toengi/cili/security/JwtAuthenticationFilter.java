package de.toengi.cili.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    // ?token= is only accepted for GET requests to binary-delivery endpoints where
    // Authorization headers cannot be set (video player, PDF viewer, subtitle tracks, downloads).
    private static final Pattern MEDIA_DELIVERY_PATH =
            Pattern.compile("/api/resources/(\\d+)/(stream|preview|download|subtitles/\\d+(/download)?)$");

    private final JwtTokenProvider tokenProvider;
    private final UserDetailsServiceImpl userDetailsService;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain)
            throws ServletException, IOException {

        String username = resolveUsername(request);

        if (username != null) {
            var userDetails = userDetailsService.loadUserByUsername(username);

            var auth = new UsernamePasswordAuthenticationToken(
                    userDetails, null, userDetails.getAuthorities());
            auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(auth);
        }

        chain.doFilter(request, response);
    }

    /**
     * Ermittelt den Benutzer aus Bearer-Header oder (nur für Medien-GETs) aus ?token=.
     * Media-Tokens gelten ausschließlich als ?token= für die Resource, für die sie ausgestellt
     * wurden; als Bearer oder für andere Pfade/Resources werden sie ignoriert.
     */
    private String resolveUsername(HttpServletRequest request) {
        String bearer = request.getHeader("Authorization");
        if (StringUtils.hasText(bearer) && bearer.startsWith("Bearer ")) {
            Claims claims = tokenProvider.parseValidClaims(bearer.substring(7));
            return claims != null && !JwtTokenProvider.isMediaToken(claims) ? claims.getSubject() : null;
        }
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return null;
        }
        Matcher m = MEDIA_DELIVERY_PATH.matcher(request.getServletPath());
        String queryToken = request.getParameter("token");
        if (!m.matches() || !StringUtils.hasText(queryToken)) {
            return null;
        }
        Claims claims = tokenProvider.parseValidClaims(queryToken);
        if (claims == null) {
            return null;
        }
        if (JwtTokenProvider.isMediaToken(claims)) {
            long pathResourceId = Long.parseLong(m.group(1));
            Long tokenResourceId = JwtTokenProvider.mediaResourceId(claims);
            return tokenResourceId != null && tokenResourceId == pathResourceId ? claims.getSubject() : null;
        }
        return claims.getSubject();
    }
}
