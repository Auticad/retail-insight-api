package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.data.AnalyticsRepository;
import io.github.auticad.retailapi.domain.service.CategoryKpi;
import io.github.auticad.retailapi.domain.service.MonthOverMonth;
import io.github.auticad.retailapi.domain.service.MonthlyRevenue;
import io.github.auticad.retailapi.domain.service.ProductRank;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Gli unici strumenti con cui il chatbot legge i dati di vendita. Ognuno esegue una query FISSA e parametrizzata
 * attraverso l'utente agent_ro (solo SELECT sulla vista v_sales_enriched): il modello sceglie i parametri,
 * non scrive mai SQL. Una nuova istanza per ogni richiesta, con la propria {@link Evidence}.
 */
public class SalesTools {

    private final AnalyticsRepository analytics;
    private final JdbcClient readOnly;
    private final Evidence evidence;

    public SalesTools(AnalyticsRepository analytics, JdbcClient readOnly, Evidence evidence) {
        this.analytics = analytics;
        this.readOnly = readOnly;
        this.evidence = evidence;
    }

    @Tool(description = "Elenca i negozi della catena con il loro codice (store_id) e la città. Chiamala quando conosci solo la città.")
    public String list_stores() {
        evidence.call();
        return readOnly.sql("SELECT DISTINCT store_id, city FROM v_sales_enriched ORDER BY store_id")
                .query((rs, n) -> rs.getString("store_id") + " = " + rs.getString("city"))
                .list().stream().collect(Collectors.joining("\n"));
    }

    @Tool(description = "Fatturato di un negozio in un mese, con la variazione percentuale sul mese precedente (se esiste).")
    public String monthly_revenue(@ToolParam(description = "codice del negozio, per esempio S1") String storeId,
                                  @ToolParam(description = "mese nel formato AAAA-MM, per esempio 2026-11") String month) {
        evidence.call();
        YearMonth ym = parse(month);
        List<MonthOverMonth> rows = analytics.monthOverMonth().stream()
                .filter(m -> m.storeId().equalsIgnoreCase(storeId) && YearMonth.from(m.month()).equals(ym)).toList();
        if (rows.isEmpty()) {
            return "ERRORE: nessun dato per il negozio " + storeId + " nel mese " + ym + ". Controlla il codice con list_stores.";
        }
        MonthOverMonth m = rows.getFirst();
        evidence.number(m.revenue());
        evidence.number(m.rank());
        StringBuilder sb = new StringBuilder(m.storeId() + " " + ym + ": fatturato " + euro(m.revenue()) + ", posizione " + m.rank() + " su 5");
        if (m.hasChange()) {
            evidence.percentage(m.changePct());
            sb.append(", variazione sul mese precedente ").append(String.format(Locale.ITALY, "%+.2f%%", m.changePct()));
        } else {
            sb.append(", nessun mese precedente per il confronto");
        }
        return sb.toString();
    }

    @Tool(description = "Fatturato di tutti i negozi in un mese, con variazione percentuale e posizione, dal più alto al più basso.")
    public String month_over_month(@ToolParam(description = "mese nel formato AAAA-MM") String month) {
        evidence.call();
        YearMonth ym = parse(month);
        List<MonthOverMonth> rows = analytics.monthOverMonth().stream()
                .filter(m -> YearMonth.from(m.month()).equals(ym)).toList();
        if (rows.isEmpty()) {
            return "ERRORE: nessuna vendita nel mese " + ym + ".";
        }
        return rows.stream().map(m -> {
            evidence.number(m.revenue());
            evidence.number(m.rank());
            String change = "nessun mese precedente";
            if (m.hasChange()) {
                evidence.percentage(m.changePct());
                change = String.format(Locale.ITALY, "%+.2f%%", m.changePct());
            }
            return m.rank() + ". " + m.storeId() + ": " + euro(m.revenue()) + " (" + change + ")";
        }).collect(Collectors.joining("\n"));
    }

    @Tool(description = "Fatturato mensile di ogni negozio per tutti i mesi disponibili (una riga per negozio e mese).")
    public String revenue_by_store_and_month() {
        evidence.call();
        return analytics.revenueByStoreAndMonth().stream().map((MonthlyRevenue m) -> {
            evidence.number(m.revenue());
            return m.storeId() + " " + m.city() + " " + YearMonth.from(m.month()) + ": " + euro(m.revenue());
        }).collect(Collectors.joining("\n"));
    }

    @Tool(description = "Prodotti che generano più margine (in euro) in un periodo, dal più alto al più basso.")
    public String top_products_by_margin(@ToolParam(description = "data iniziale AAAA-MM-GG") String from,
                                         @ToolParam(description = "data finale AAAA-MM-GG") String to,
                                         @ToolParam(description = "quanti prodotti restituire, da 1 a 12") int limit) {
        evidence.call();
        LocalDate f = date(from);
        LocalDate t = date(to);
        if (t.isBefore(f)) {
            return "ERRORE: la data finale precede quella iniziale.";
        }
        List<ProductRank> top = analytics.topProductsByMargin(f, t, Math.max(1, Math.min(limit, 12)));
        return top.stream().map(r -> {
            evidence.number(r.value());
            return r.sku() + " " + r.name() + ": margine " + euro(r.value());
        }).collect(Collectors.joining("\n"));
    }

    @Tool(description = "Fatturato, margine e margine percentuale di ogni categoria di prodotto in un periodo.")
    public String margin_by_category(@ToolParam(description = "data iniziale AAAA-MM-GG") String from,
                                     @ToolParam(description = "data finale AAAA-MM-GG") String to) {
        evidence.call();
        LocalDate f = date(from);
        LocalDate t = date(to);
        if (t.isBefore(f)) {
            return "ERRORE: la data finale precede quella iniziale.";
        }
        return analytics.marginByCategory(f, t).stream().map((CategoryKpi k) -> {
            evidence.number(k.revenue());
            evidence.number(k.margin());
            evidence.percentage(k.marginPct());
            evidence.number(k.skus());
            return k.category() + ": fatturato " + euro(k.revenue()) + ", margine " + euro(k.margin())
                    + ", margine percentuale " + String.format(Locale.ITALY, "%.2f%%", k.marginPct()) + ", " + k.skus() + " prodotti";
        }).collect(Collectors.joining("\n"));
    }

    private static YearMonth parse(String month) {
        try {
            return YearMonth.parse(month.strip());
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException("mese non valido: «" + month + "». Usa il formato AAAA-MM, per esempio 2026-11.");
        }
    }

    private static LocalDate date(String value) {
        try {
            return LocalDate.parse(value.strip());
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException("data non valida: «" + value + "». Usa il formato AAAA-MM-GG.");
        }
    }

    static String euro(BigDecimal value) {
        return String.format(Locale.ITALY, "%,.2f €", value);
    }
}
