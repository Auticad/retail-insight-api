package io.github.auticad.retailapi.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;

/**
 * Due connessioni al database con permessi diversi.
 * <ul>
 *   <li>principale: l'utente proprietario, usato da Flyway e dalle scritture dell'applicazione (utenti, quote, importazioni);</li>
 *   <li>sola lettura: l'utente {@code agent_ro}, l'unico che il chatbot può usare per leggere vendite e documenti.
 *       Anche se uno strumento AI avesse un difetto, da questa connessione il database non permette di modificare né di leggere altro.</li>
 * </ul>
 * Definendo noi i DataSource, la configurazione automatica di Spring Boot si fa da parte: per questo il principale è dichiarato qui.
 */
@Configuration
public class DataSourceConfig {

    public static final String READ_ONLY = "readOnly";

    @Bean
    @Primary
    @ConfigurationProperties("spring.datasource")
    public DataSourceProperties dataSourceProperties() {
        return new DataSourceProperties();
    }

    @Bean
    @Primary
    public DataSource dataSource(DataSourceProperties properties) {
        HikariDataSource ds = properties.initializeDataSourceBuilder().type(HikariDataSource.class).build();
        ds.setPoolName("retail-owner");
        ds.setMaximumPoolSize(10);
        return ds;
    }

    @Bean(name = "readOnlyDataSource", destroyMethod = "close")
    public HikariDataSource readOnlyDataSource(AppProperties props) {
        HikariDataSource ds = new HikariDataSource();
        ds.setPoolName("retail-readonly");
        ds.setJdbcUrl(props.readOnlyDatasource().url());
        ds.setUsername(props.readOnlyDatasource().username());
        ds.setPassword(props.readOnlyDatasource().password());
        ds.setMaximumPoolSize(4);
        ds.setReadOnly(true);                 // oltre ai permessi del ruolo, la sessione è dichiarata di sola lettura
        ds.setInitializationFailTimeout(-1);  // non blocca l'avvio se il ruolo non esiste ancora: Flyway lo crea dopo
        return ds;
    }

    /** Il JdbcClient predefinito (utente proprietario). Va dichiarato perché Boot non ne crea uno se ne esiste già uno qualsiasi. */
    @Bean
    @Primary
    public JdbcClient ownerJdbc(DataSource dataSource) {
        return JdbcClient.create(dataSource);
    }

    @Bean
    @Qualifier(READ_ONLY)
    public JdbcClient readOnlyJdbc(@Qualifier("readOnlyDataSource") DataSource ds) {
        return JdbcClient.create(ds);
    }
}
