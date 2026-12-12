package io.github.auticad.retailapi.data;

import io.github.auticad.retailapi.domain.service.CategoryKpi;
import io.github.auticad.retailapi.domain.service.MonthOverMonth;
import io.github.auticad.retailapi.domain.service.MonthlyRevenue;
import io.github.auticad.retailapi.domain.service.ProductRank;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Le quattro analisi calcolate dal database (voce 15 e strumenti del chatbot). Il testo SQL sta in
 * {@code src/main/resources/db/queries/*.sql}, lo stesso che si prova con psql. Ogni valore esterno viaggia come parametro
 * posizionale: nessuno entra nel testo SQL, e un modello linguistico che sceglie gli argomenti non può iniettare comandi.
 *
 * Le istanze sono due, con lo stesso codice e connessioni diverse: quella del proprietario (usata dalle API) e quella di
 * sola lettura (usata dal chatbot). Vedi {@code AnalyticsConfig}.
 */
public class AnalyticsRepository {

    private final JdbcClient jdbc;

    public AnalyticsRepository(JdbcClient jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc);
    }

    public List<MonthlyRevenue> revenueByStoreAndMonth() {
        return jdbc.sql(sql("revenue_by_store_month"))
                .query((rs, n) -> new MonthlyRevenue(rs.getString("store_id"), rs.getString("city"),
                        rs.getObject("month", LocalDate.class), rs.getBigDecimal("revenue")))
                .list();
    }

    public List<ProductRank> topProductsByMargin(LocalDate from, LocalDate to, int limit) {
        requirePeriod(from, to);
        if (limit < 1) {
            throw new IllegalArgumentException("limit deve essere almeno 1: " + limit);
        }
        return jdbc.sql(sql("top_products_by_margin")).param(from).param(to).param(limit)
                .query((rs, n) -> new ProductRank(rs.getString("sku"), rs.getString("name"), rs.getBigDecimal("margin")))
                .list();
    }

    public List<CategoryKpi> marginByCategory(LocalDate from, LocalDate to) {
        requirePeriod(from, to);
        return jdbc.sql(sql("margin_by_category")).param(from).param(to)
                .query((rs, n) -> new CategoryKpi(rs.getString("category"), rs.getBigDecimal("revenue"),
                        rs.getBigDecimal("margin"), rs.getBigDecimal("margin_pct"), rs.getLong("skus")))
                .list();
    }

    public List<MonthOverMonth> monthOverMonth() {
        return jdbc.sql(sql("month_over_month"))
                .query((rs, n) -> new MonthOverMonth(rs.getString("store_id"), rs.getObject("month", LocalDate.class),
                        rs.getBigDecimal("revenue"), rs.getBigDecimal("change_pct"), rs.getInt("rank_in_month")))
                .list();
    }

    static String sql(String name) {
        String path = "/db/queries/" + name + ".sql";
        try (InputStream in = AnalyticsRepository.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("query non trovata nel classpath: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("lettura di " + path + " non riuscita", e);
        }
    }

    private static void requirePeriod(LocalDate from, LocalDate to) {
        Objects.requireNonNull(from, "data iniziale obbligatoria");
        Objects.requireNonNull(to, "data finale obbligatoria");
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("la data finale " + to + " precede quella iniziale " + from);
        }
    }
}
