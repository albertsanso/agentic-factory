package dev.asf.platform.portal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serves the portal under {@code /portal}. A path that names no file is a page of the portal, which finds its content
 * itself, so it gets {@code index.html}; only a missing asset is a 404.
 */
class PortalPages implements WebMvcConfigurer {

    /** Only what the portal brings itself: whatever slips into a page can load nothing and send nothing elsewhere. */
    static final String POLICY = "default-src 'none'; script-src 'self'; style-src 'self'; font-src 'self'; "
            + "img-src 'self'; connect-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";

    private final PortalFiles files;

    PortalPages(PortalFiles files) {
        this.files = files;
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        if (files.served()) {
            registry.addRedirectViewController("/", "/portal/");
            registry.addRedirectViewController("/portal", "/portal/");
            registry.addViewController("/portal/").setViewName("forward:/portal/index.html");
        }
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        if (!files.served()) {
            return;
        }
        // Their names hold a hash of their content.
        registry.addResourceHandler("/portal/assets/**")
                .addResourceLocations(files.directory().resolve("assets").toUri().toString() + "/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
        registry.addResourceHandler("/portal/**")
                .addResourceLocations(files.directory().toUri().toString())
                .setCacheControl(CacheControl.noStore())
                .resourceChain(false)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String path, Resource location) throws IOException {
                        var file = super.getResource(path, location);
                        return file != null ? file : location.createRelative("index.html");
                    }
                });
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        response.setHeader("Content-Security-Policy", POLICY);
                        response.setHeader("X-Content-Type-Options", "nosniff");
                        response.setHeader("Referrer-Policy", "no-referrer");
                        return true;
                    }
                })
                .addPathPatterns("/portal", "/portal/**");
    }
}
