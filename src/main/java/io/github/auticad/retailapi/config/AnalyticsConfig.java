package io.github.auticad.retailapi.config;

import io.github.auticad.retailapi.data.AnalyticsRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration
public class AnalyticsConfig {

    public static final String READ_ONLY_ANALYTICS = "readOnlyAnalytics";

    @Bean
    @Primary
    public AnalyticsRepository analytics(JdbcClient jdbc) {
        return new AnalyticsRepository(jdbc);
    }

    /** Quella che il chatbot può toccare: passa dall'utente agent_ro. */
    @Bean(name = READ_ONLY_ANALYTICS)
    public AnalyticsRepository readOnlyAnalytics(@Qualifier(DataSourceConfig.READ_ONLY) JdbcClient readOnly) {
        return new AnalyticsRepository(readOnly);
    }
}
