package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.data.SalesStore;
import io.github.auticad.retailapi.domain.model.Store;
import io.github.auticad.retailapi.domain.service.RevenueOutliers;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Anomalie di incasso: il rilevamento è statistico ({@link RevenueOutliers}) e non usa il modello. Il modello, su richiesta,
 * scrive solo un commento breve sui casi più forti; se non c'è nessuna anomalia non viene chiamato e la quota non si consuma.
 */
@Service
public class OutlierService {

    static final int MAX_IN_PROMPT = 10;

    public record Result(LocalDate from, LocalDate to, List<RevenueOutliers.Outlier> outliers, int examinedStoreDays, String table,
                         String comment, List<String> warnings) {
    }

    private final ModelGateway gateway;
    private final UsageLimiter limiter;
    private final SalesStore store;

    public OutlierService(ModelGateway gateway, UsageLimiter limiter, SalesStore store) {
        this.gateway = gateway;
        this.limiter = limiter;
        this.store = store;
    }

    /** Le anomalie degli ultimi {@code days} giorni con vendite, senza il modello. */
    public Result detect(int days) {
        SalesStore.Snapshot snap = store.current();
        LocalDate to = snap.analytics().lastDate()
                .orElseThrow(() -> new IllegalStateException("nessuna vendita caricata: importa il CSV con «Importa il CSV nel database» o cambia sorgente con «Sorgente dei dati»"));
        LocalDate from = to.minusDays(days - 1L);
        Set<String> ids = store.stores().findAll().stream().map(Store::getId).collect(Collectors.toSet());
        List<RevenueOutliers.Outlier> found = RevenueOutliers.detect(snap.sales(), ids, from, to);
        long examined = snap.sales().stream().filter(s -> !s.date().isBefore(from) && !s.date().isAfter(to) && ids.contains(s.storeId()))
                .map(s -> s.storeId() + s.date()).distinct().count();
        return new Result(from, to, found, (int) examined, table(found, cityNames()), null, List.of());
    }

    public Result comment(String username, int days) {
        Result base = detect(days);
        if (base.outliers().isEmpty()) {
            return new Result(base.from(), base.to(), base.outliers(), base.examinedStoreDays(), base.table(),
                    "Nessuna anomalia nel periodo: gli incassi sono in linea con il solito. Il modello non è stato interpellato.", List.of());
        }
        String table = table(base.outliers().stream().limit(MAX_IN_PROMPT).toList(), cityNames());
        List<Double> allowed = new ArrayList<>();
        List<Double> percentages = new ArrayList<>();
        for (RevenueOutliers.Outlier o : base.outliers().stream().limit(MAX_IN_PROMPT).toList()) {
            allowed.add(o.revenue().doubleValue());
            allowed.add(o.usual().doubleValue());
            allowed.add((double) o.date().getDayOfMonth());
            allowed.add((double) o.date().getYear());
            if (o.deviationPct() != null) {
                percentages.add(o.deviationPct().doubleValue());
            }
        }
        allowed.addAll(percentages);
        allowed.add((double) Math.min(base.outliers().size(), MAX_IN_PROMPT));
        allowed.add((double) base.outliers().size());
        return limiter.job(username, UsageLimiter.AI_JOB, () -> {
            List<Message> messages = new ArrayList<>(List.of(new SystemMessage(Prompts.load("outlier-comment")),
                    new UserMessage("<anomalie>\nPeriodo: dal " + base.from() + " al " + base.to() + ". Anomalie trovate: " + base.outliers().size()
                            + ". Nella tabella le " + Math.min(base.outliers().size(), MAX_IN_PROMPT) + " più forti.\n" + table + "</anomalie>")));
            String text = gateway.text(messages);
            List<String> bad = NumberGuard.unsupported(text, allowed, percentages);
            if (!bad.isEmpty()) {
                messages.add(new AssistantMessage(text));
                messages.add(new UserMessage("Correzione: i numeri " + String.join(", ", bad)
                        + " non sono nella tabella. Riscrivi usando solo i numeri della tabella."));
                text = gateway.text(messages);
                bad = NumberGuard.unsupported(text, allowed, percentages);
            }
            return new Result(base.from(), base.to(), base.outliers(), base.examinedStoreDays(), base.table(), MarkdownSanitizer.clean(text),
                    bad.isEmpty() ? List.of() : List.of("Numeri non presenti nei dati (verifica a mano): " + String.join(", ", bad)));
        });
    }

    private Map<String, String> cityNames() {
        Map<String, String> names = new HashMap<>();
        store.stores().findAll().forEach(s -> names.put(s.getId(), s.getCity()));
        return names;
    }

    static String table(List<RevenueOutliers.Outlier> outliers, Map<String, String> cities) {
        StringBuilder sb = new StringBuilder("negozio | data | giorno | incasso in euro | incasso abituale in euro | scostamento\n");
        for (RevenueOutliers.Outlier o : outliers) {
            sb.append(cities.getOrDefault(o.storeId(), o.storeId())).append(" | ").append(o.date()).append(" | ")
                    .append(o.weekday().getDisplayName(TextStyle.FULL, Locale.ITALY)).append(" | ")
                    .append(String.format(Locale.ITALY, "%,.0f", o.revenue())).append(" | ")
                    .append(String.format(Locale.ITALY, "%,.0f", o.usual())).append(" | ")
                    .append(o.deviationPct() == null ? "n.d." : String.format(Locale.ITALY, "%+.1f%%", o.deviationPct())).append('\n');
        }
        return sb.toString();
    }
}
