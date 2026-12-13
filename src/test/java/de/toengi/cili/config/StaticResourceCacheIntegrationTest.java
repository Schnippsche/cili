package de.toengi.cili.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cache-Header für die ausgelieferte SPA: Dateien mit Hash im Namen dürfen dauerhaft gecacht
 * werden, alles was auf neue Builds verweist (sw.js, index.html, …) muss bei jedem Aufruf
 * revalidiert werden — sonst liefert Cloudflare/der Browser einen veralteten Service Worker.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StaticResourceCacheIntegrationTest {

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void overrideStorageBasePath(DynamicPropertyRegistry registry) {
        registry.add("cili.storage.base-path", () -> tempDir.toAbsolutePath().toString());
    }

    @Autowired MockMvc mockMvc;

    @Test
    void serviceWorker_isRevalidatedOnEveryRequest() throws Exception {
        mockMvc.perform(get("/sw.js"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache"));
        mockMvc.perform(get("/registerSW.js"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache"));
    }

    @Test
    void indexHtmlAndManifest_areRevalidatedOnEveryRequest() throws Exception {
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache"));
        mockMvc.perform(get("/manifest.webmanifest"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache"));
    }

    @Test
    void spaRoute_fallsBackToIndexHtmlWithoutLongCaching() throws Exception {
        mockMvc.perform(get("/folders/12"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<div id=\"root\">")))
                .andExpect(header().string("Cache-Control", "no-cache"));
    }

    @Test
    void hashedAsset_isCachedImmutableForOneYear() throws Exception {
        Resource[] assets = new PathMatchingResourcePatternResolver().getResources("classpath:/static/assets/*.js");
        assumeTrue(assets.length > 0, "Kein Frontend-Build vorhanden (static/assets leer)");

        mockMvc.perform(get("/assets/" + assets[0].getFilename()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"));
    }

    @Test
    void workboxRuntime_isCachedImmutableForOneYear() throws Exception {
        Resource[] workbox = new PathMatchingResourcePatternResolver().getResources("classpath:/static/workbox-*.js");
        assumeTrue(workbox.length > 0, "Kein Frontend-Build vorhanden (workbox-*.js fehlt)");

        mockMvc.perform(get("/" + workbox[0].getFilename()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"));
    }

    @Test
    void missingHashedAsset_returns404InsteadOfIndexHtml() throws Exception {
        // Sonst würde index.html unter einer Asset-URL ein Jahr lang gecacht
        mockMvc.perform(get("/assets/index-gibtEsNicht.js"))
                .andExpect(status().isNotFound());
    }

    @Test
    void icons_areCachedForSevenDays() throws Exception {
        mockMvc.perform(get("/favicon.svg"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=604800, public"));
    }
}
