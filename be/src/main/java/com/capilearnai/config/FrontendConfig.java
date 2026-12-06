package com.capilearnai.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Serves the built React app (frontend/dist, made by "npm run build") from the backend, so the whole site has one
 * address: needed for sharing it through a tunnel. The Vite dev server on port 5173 keeps working for local use.
 * The folder is read on each request, so rebuilding the frontend needs no backend restart.
 */
@Configuration
public class FrontendConfig implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(FrontendConfig.class);

    private final Path dist;

    public FrontendConfig(@Value("${app.frontend.dist:../frontend/dist}") String dist) {
        this.dist = Path.of(dist).toAbsolutePath().normalize();
        if (Files.isRegularFile(this.dist.resolve("index.html"))) {
            log.info("Serving the built frontend from {}", this.dist);
        } else {
            log.info("No built frontend in {} yet (run \"npm run build\" in frontend to serve the site from this port).", this.dist);
        }
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = dist.toUri().toString();
        // Vite puts a content hash in these file names, so they can be cached for good.
        registry.addResourceHandler("/assets/**")
                .addResourceLocations(location + "assets/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
        // Everything else (index.html, the Python runtime, icons) is checked for changes on each visit.
        registry.addResourceHandler("/**")
                .addResourceLocations(location)
                .setCacheControl(CacheControl.noCache());
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/").setViewName("forward:/index.html");
    }
}
