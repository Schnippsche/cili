package de.toengi.cili.config;

import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Value("${cili.cors.allowed-origins:http://localhost:*}")
    private String[] allowedOrigins;

    /**
     * Cache-Strategie für die SPA (setzt eigene Header, damit Spring Securitys pauschales
     * "no-store" nicht greift):
     * <ul>
     *   <li>Dateien mit Inhalts-Hash im Namen (Vite-Assets, Workbox-Runtime): ein Jahr, immutable.
     *       Fehlende Dateien → 404, nie index.html (sonst wäre die unter einer Asset-URL ein Jahr gecacht).</li>
     *   <li>Icons: 7 Tage.</li>
     *   <li>sw.js, registerSW.js, index.html, Manifest und SPA-Routen: no-cache — bei jedem Aufruf
     *       revalidieren, damit ein neuer Build sofort ankommt.</li>
     * </ul>
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        CacheControl hashedFiles = CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable();
        // Bei "/assets/**" ist der aufgelöste Pfad relativ zum Muster → Location muss static/assets/ sein
        registry.addResourceHandler("/assets/**")
                .addResourceLocations("classpath:/static/assets/")
                .setCacheControl(hashedFiles);
        registry.addResourceHandler("/workbox-*.js")
                .addResourceLocations("classpath:/static/")
                .setCacheControl(hashedFiles);

        registry.addResourceHandler("/favicon.ico", "/favicon.svg", "/apple-touch-icon.png", "/pwa-*.png")
                .addResourceLocations("classpath:/static/")
                .setCacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic());

        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .setCacheControl(CacheControl.noCache())
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(@NonNull String resourcePath, @NonNull Resource location) throws IOException {
                        Resource requested = location.createRelative(resourcePath);
                        return (requested.exists() && requested.isReadable())
                                ? requested
                                : new ClassPathResource("/static/index.html");
                    }
                });
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
