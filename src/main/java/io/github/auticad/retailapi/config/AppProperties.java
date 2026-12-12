package io.github.auticad.retailapi.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.ZoneId;

/** Le proprietà con prefisso {@code app.*} di application.yaml, lette una volta e immutabili. */
@ConfigurationProperties("app")
public record AppProperties(
        ReadOnlyDatasource readOnlyDatasource,
        Bootstrap bootstrap,
        Security security,
        Limits limits,
        Data data,
        Rag rag) {

    public record ReadOnlyDatasource(String url, String username, String password) {
    }

    /** Utenti creati al primo avvio. Le password arrivano da variabili d'ambiente e sono salvate solo come hash. */
    public record Bootstrap(@DefaultValue("admin") String adminUsername, @DefaultValue("") String adminPassword,
                            @DefaultValue("") String userUsername, @DefaultValue("") String userPassword) {
    }

    public record Security(@DefaultValue("5") int maxFailedAttempts, @DefaultValue("15") int lockMinutes) {
    }

    public record Limits(@DefaultValue("Europe/Rome") ZoneId timezone,
                         @DefaultValue("20") int chatQuestionsPerDay,
                         @DefaultValue("30") int aiJobsPerDay,
                         @DefaultValue("500") int maxQuestionChars) {
    }

    public record Data(@DefaultValue("data/sales.csv") String salesCsv,
                       @DefaultValue("data/reviews.csv") String reviewsCsv,
                       @DefaultValue("true") boolean importOnStart) {
    }

    public record Rag(@DefaultValue("knowledge/company") String docsDir,
                      @DefaultValue("4") int topK,
                      @DefaultValue("0.30") double minScore) {
    }
}
