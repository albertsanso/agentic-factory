package dev.asf.platform.observability;

import jakarta.servlet.Filter;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextConfiguration;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextType;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;

/**
 * Only for a management port of its own, which has a child context: on the port of the API this filter would
 * take the API away. A runtime that scans this package also finds this class, in the root context.
 */
@ManagementContextConfiguration(value = ManagementContextType.CHILD, proxyBeanMethods = false)
class ManagementPortConfiguration {

    @Bean
    FilterRegistrationBean<Filter> healthEndpointsOnly(ApplicationContext context) {
        var filter = HealthEndpointsOnly.filter();
        filter.setEnabled(context.getParent() != null);
        return filter;
    }
}
