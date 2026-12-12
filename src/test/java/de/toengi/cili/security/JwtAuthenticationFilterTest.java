package de.toengi.cili.security;

import de.toengi.cili.config.JwtConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtAuthenticationFilterTest {

    JwtTokenProvider tokenProvider;
    JwtAuthenticationFilter filter;
    CiliUserDetails user;

    @BeforeEach
    void setUp() {
        JwtConfig cfg = new JwtConfig();
        cfg.setSecret(Base64.getEncoder().encodeToString(new byte[64]));
        cfg.init();
        tokenProvider = new JwtTokenProvider(cfg);

        user = mock(CiliUserDetails.class);
        when(user.getUsername()).thenReturn("alice");
        when(user.getUserId()).thenReturn(7L);
        when(user.getRole()).thenReturn(de.toengi.cili.model.enums.UserRole.USER);

        UserDetailsServiceImpl uds = mock(UserDetailsServiceImpl.class);
        UserDetails loaded = mock(CiliUserDetails.class);
        when(loaded.getUsername()).thenReturn("alice");
        when(uds.loadUserByUsername("alice")).thenReturn(loaded);

        filter = new JwtAuthenticationFilter(tokenProvider, uds);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private Authentication run(String method, String path, String queryToken, String bearer) throws Exception {
        SecurityContextHolder.clearContext();
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        req.setServletPath(path);
        if (queryToken != null) req.setParameter("token", queryToken);
        if (bearer != null) req.addHeader("Authorization", "Bearer " + bearer);
        filter.doFilter(req, new MockHttpServletResponse(), new MockFilterChain());
        return SecurityContextHolder.getContext().getAuthentication();
    }

    @Test
    void mediaToken_authenticatesStreamOfSameResource() throws Exception {
        String t = tokenProvider.generateMediaToken(user, 3312L);
        assertThat(run("GET", "/api/resources/3312/stream", t, null)).isNotNull();
        assertThat(run("GET", "/api/resources/3312/subtitles/5", t, null)).isNotNull();
    }

    @Test
    void mediaToken_rejectedForOtherResource() throws Exception {
        String t = tokenProvider.generateMediaToken(user, 3312L);
        assertThat(run("GET", "/api/resources/3313/stream", t, null)).isNull();
    }

    @Test
    void mediaToken_rejectedAsBearerAndOnNonMediaPaths() throws Exception {
        String t = tokenProvider.generateMediaToken(user, 3312L);
        assertThat(run("GET", "/api/resources/3312", null, t)).isNull();
        assertThat(run("GET", "/api/resources/3312/media-token", t, null)).isNull();
        assertThat(tokenProvider.isTokenValid(t)).isFalse();
    }

    @Test
    void accessToken_stillWorksAsBearerAndQueryParam() throws Exception {
        String t = tokenProvider.generateAccessToken(user);
        assertThat(run("GET", "/api/resources/1", null, t)).isNotNull();
        assertThat(run("GET", "/api/resources/1/stream", t, null)).isNotNull();
    }
}
