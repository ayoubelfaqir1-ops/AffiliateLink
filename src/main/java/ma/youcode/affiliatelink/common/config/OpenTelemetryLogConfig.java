package ma.youcode.affiliatelink.common.config;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Connects Spring Boot's auto-configured OpenTelemetry instance to the Logback OTLP appender
 * once the application context starts. Uses ObjectProvider so slice tests (@WebMvcTest) stay safe.
 */
@Configuration(proxyBeanMethods = false)
public class OpenTelemetryLogConfig {

    @Bean
    public InitializingBean installOpenTelemetryAppender(ObjectProvider<OpenTelemetry> openTelemetryProvider) {
        return () -> openTelemetryProvider.ifAvailable(OpenTelemetryAppender::install);
    }
}
