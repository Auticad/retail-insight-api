package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.config.AppProperties;
import io.github.auticad.retailapi.config.AiConfig;
import io.github.auticad.retailapi.config.AnalyticsConfig;
import io.github.auticad.retailapi.config.DataSourceConfig;
import io.github.auticad.retailapi.data.AnalyticsRepository;
import io.github.auticad.retailapi.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Il chatbot (voci 19 e 21). Una richiesta attraversa sempre le stesse barriere:
 * lunghezza → chiave → proprietà della conversazione → quota → router → strumenti di sola lettura →
 * controllo dei numeri e delle citazioni → una sola riscrittura → pulizia del Markdown.
 */
@Service
public class ChatService {

    public enum Mode { AGENT, ASSISTANT }

    public record Reply(String conversationId, Route route, String answer, int remaining, int limit,
                        List<String> sources, List<String> warnings) {
    }

    static final String REFUSAL = "Posso rispondere solo a domande sui dati di vendita dei negozi e sui documenti aziendali "
            + "indicizzati (resi, sconti, orari, inventario, trasferimenti, privacy, cassa, promozioni). Questa domanda è fuori ambito.";
    static final String NO_RULE = "Non trovo questa regola nei documenti aziendali.";
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final Pattern CITATION = Pattern.compile("\\[([\\w.-]+\\.md)]");
    private static final Pattern LIST_MARKER = Pattern.compile("(?m)^\\s*(?:\\d{1,2}[.)]|[-*+])\\s+");
    private static final int MEMORY_TURNS = 6;

    private final ModelGateway gateway;
    private final QuestionRouter router;
    private final UsageLimiter limiter;
    private final AiGuard guard;
    private final ChatMemory memory;
    private final JdbcClient jdbc;
    private final JdbcClient readOnlyJdbc;
    private final AnalyticsRepository readOnlyAnalytics;
    private final VectorStore readOnlyStore;
    private final AppProperties props;
    private final Clock clock;

    public ChatService(ModelGateway gateway, QuestionRouter router, UsageLimiter limiter, AiGuard guard, ChatMemory memory,
                       JdbcClient jdbc, @Qualifier(DataSourceConfig.READ_ONLY) JdbcClient readOnlyJdbc,
                       @Qualifier(AnalyticsConfig.READ_ONLY_ANALYTICS) AnalyticsRepository readOnlyAnalytics,
                       @Qualifier(AiConfig.READ_ONLY_STORE) VectorStore readOnlyStore, AppProperties props, Clock clock) {
        this.gateway = gateway;
        this.router = router;
        this.limiter = limiter;
        this.guard = guard;
        this.memory = memory;
        this.jdbc = jdbc;
        this.readOnlyJdbc = readOnlyJdbc;
        this.readOnlyAnalytics = readOnlyAnalytics;
        this.readOnlyStore = readOnlyStore;
        this.props = props;
        this.clock = clock;
    }

    public Reply ask(String username, Mode mode, String conversationId, String rawQuestion) {
        String question = normalize(rawQuestion);
        guard.require();
        String id = conversation(username, mode, conversationId);
        int remaining = limiter.consume(username, UsageLimiter.CHAT);
        try {
            return answer(username, mode, id, question, remaining);
        } catch (RuntimeException e) {
            limiter.refund(username, UsageLimiter.CHAT);       // un errore del servizio non deve costare una domanda
            throw e;
        }
    }

    public int remaining(String username) {
        return limiter.remaining(username, UsageLimiter.CHAT);
    }

    // ---------------------------------------------------------------------------------------------------------------

    private Reply answer(String username, Mode mode, String id, String question, int remaining) {
        List<Message> prior = new ArrayList<>(memory.get(id));
        String previous = lastUserQuestion(prior);
        Route route = router.route(question, previous);
        int limit = limiter.limitFor(UsageLimiter.CHAT);
        if (route == Route.OUT_OF_SCOPE) {
            remember(id, mode, prior, question, REFUSAL);
            return new Reply(id, route, REFUSAL, remaining, limit, List.of(), List.of());
        }
        Period period = period();
        if (route != Route.POLICY && period == null) {
            String msg = "Il database delle vendite è vuoto: un amministratore deve importare il CSV (voce 14) e ricaricare la sorgente (voce 13).";
            remember(id, mode, prior, question, msg);
            return new Reply(id, route, msg, remaining, limit, List.of(), List.of());
        }

        Evidence evidence = new Evidence();
        List<Object> tools = new ArrayList<>();
        if (route == Route.DATA || route == Route.BOTH) {
            tools.add(new SalesTools(readOnlyAnalytics, readOnlyJdbc, evidence));
        }
        if (route == Route.POLICY || route == Route.BOTH) {
            tools.add(new DocTools(readOnlyStore, evidence, props.rag().topK(), props.rag().minScore(),
                    () -> readOnlyJdbc.sql("SELECT EXISTS (SELECT 1 FROM doc_chunks)").query(Boolean.class).single()));
        }
        if (mode == Mode.AGENT) {
            tools.add(new MemoryTools(jdbc, username));
        }
        String system = Prompts.load(switch (route) {
            case DATA -> "data-analyst";
            case POLICY -> "policy-assistant";
            default -> "both-assistant";
        }, Map.of("today", LocalDate.now(clock.withZone(props.limits().timezone())).toString(),
                "from", period == null ? "-" : period.from().toString(), "to", period == null ? "-" : period.to().toString()));

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(system));
        if (mode == Mode.ASSISTANT) {
            messages.addAll(tail(prior));
        }
        messages.add(new UserMessage(question));

        String text = generate(mode, id, messages, tools);
        List<String> warnings = new ArrayList<>();
        List<String> problems = problems(text, question, route, evidence, period);
        if (!problems.isEmpty()) {
            if (mode == Mode.AGENT) {                          // la riscrittura non passa dall'advisor: la storia si passa a mano
                messages.addAll(1, tail(prior));
            }
            messages.add(new AssistantMessage(text));
            messages.add(new UserMessage("Correzione: " + String.join(" ", problems)
                    + " Riscrivi la risposta usando solo ciò che restituiscono gli strumenti, senza calcoli a mente. "
                    + "Se gli strumenti non bastano, dillo."));
            text = rewrite(messages, tools);
            problems = problems(text, question, route, evidence, period);
        }
        text = MarkdownSanitizer.clean(text);
        text = stripUnreadCitations(text, evidence, warnings);
        if (evidence.toolCalls() == 0 && route != Route.POLICY) {
            text = "Non sono riuscito a consultare i dati per rispondere con affidabilità. Riformula la domanda in modo più specifico.";
            warnings.add("Nessuno strumento è stato usato: la risposta del modello è stata scartata.");
        } else if (!problems.isEmpty()) {
            warnings.add("Verifica queste cifre prima di usarle: " + String.join("; ", problems));
        }
        remember(id, mode, prior, question, text);
        return new Reply(id, route, text, remaining, limit, evidence.sources().stream().sorted().toList(), warnings);
    }

    private String rewrite(List<Message> messages, List<Object> tools) {
        return gateway.text(messages, tools.toArray());
    }

    private String generate(Mode mode, String id, List<Message> messages, List<Object> tools) {
        Object[] t = tools.toArray();
        return mode == Mode.AGENT ? gateway.textWithMemory(messages, id, t) : gateway.text(messages, t);
    }

    /** Che cosa non torna nella risposta; vuoto se tutto è verificato. */
    private List<String> problems(String text, String question, Route route, Evidence evidence, Period period) {
        List<String> problems = new ArrayList<>();
        if (evidence.toolCalls() == 0 && route != Route.POLICY) {
            problems.add("Non hai chiamato alcuno strumento: i dati vanno letti dagli strumenti.");
            return problems;
        }
        List<Double> allowed = new ArrayList<>(evidence.numbers());
        allowed.addAll(NumberGuard.numbersIn(question));
        for (int n = 0; n <= 10; n++) {
            allowed.add((double) n);                           // numeri strutturali: elenchi, «su 5 negozi», ecc.
        }
        allowed.add((double) LocalDate.now(clock).getYear());
        if (period != null) {
            allowed.add((double) period.from().getYear());
            allowed.add((double) period.to().getYear());
        }
        List<Double> percentages = new ArrayList<>(evidence.percentages());
        percentages.addAll(NumberGuard.numbersIn(question));
        String body = LIST_MARKER.matcher(text).replaceAll("");
        List<String> bad = NumberGuard.unsupported(body, allowed, percentages);
        if (!bad.isEmpty()) {
            problems.add("I numeri " + String.join(", ", bad) + " non compaiono nei risultati degli strumenti.");
        }
        return problems;
    }

    /** Una citazione [file.md] vale solo se quel documento è stato davvero letto in questa richiesta. */
    private static String stripUnreadCitations(String text, Evidence evidence, List<String> warnings) {
        Set<String> read = new HashSet<>(evidence.sources());
        Matcher m = CITATION.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            if (read.contains(m.group(1))) {
                m.appendReplacement(out, Matcher.quoteReplacement(m.group()));
            } else {
                m.appendReplacement(out, "");
                warnings.add("Rimossa la citazione " + m.group(1) + ": il documento non è stato letto.");
            }
        }
        m.appendTail(out);
        return out.toString();
    }

    // --- conversazioni e memoria ----------------------------------------------------------------------------------

    private String conversation(String username, Mode mode, String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            String id = UUID.randomUUID().toString();
            jdbc.sql("INSERT INTO chat_conversation (id, username, mode) VALUES (:id, :u, :m)")
                    .param("id", UUID.fromString(id)).param("u", username).param("m", mode.name()).update();
            return id;
        }
        UUID uuid;
        try {
            uuid = UUID.fromString(conversationId);
        } catch (IllegalArgumentException e) {
            throw ApiException.notFound("Conversazione non trovata.");
        }
        boolean mine = jdbc.sql("SELECT count(*) FROM chat_conversation WHERE id = :id AND username = :u AND mode = :m")
                .param("id", uuid).param("u", username).param("m", mode.name()).query(Integer.class).single() > 0;
        if (!mine) {
            throw ApiException.notFound("Conversazione non trovata.");          // stessa risposta per «non esiste» e «non è tua»
        }
        return uuid.toString();
    }

    private static String lastUserQuestion(List<Message> all) {
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).getMessageType() == MessageType.USER) {
                return all.get(i).getText();
            }
        }
        return null;
    }

    /** Gli ultimi turni della conversazione, passati a mano al modello. */
    private static List<Message> tail(List<Message> all) {
        int from = Math.max(0, all.size() - MEMORY_TURNS * 2);
        return new ArrayList<>(all.subList(from, all.size()));
    }

    /**
     * Salva il turno. Nella voce 19 l'advisor ha già salvato la prima risposta del modello, prima dei controlli:
     * la memoria viene riscritta con la risposta verificata, così la versione non controllata non rientra nei turni successivi.
     */
    private void remember(String id, Mode mode, List<Message> prior, String question, String answer) {
        if (mode == Mode.AGENT) {
            memory.clear(id);
            List<Message> all = new ArrayList<>(prior);
            all.add(new UserMessage(question));
            all.add(new AssistantMessage(answer));
            memory.add(id, all);
        } else {
            memory.add(id, List.of(new UserMessage(question), new AssistantMessage(answer)));
        }
    }

    private String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            throw ApiException.badRequest("Scrivi una domanda.");
        }
        String q = raw.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ").strip();
        if (q.length() > props.limits().maxQuestionChars()) {
            throw ApiException.badRequest("La domanda è troppo lunga: massimo " + props.limits().maxQuestionChars() + " caratteri.");
        }
        return q;
    }

    private record Period(LocalDate from, LocalDate to) {
    }

    private Period period() {
        return readOnlyJdbc.sql("SELECT min(sale_date) AS f, max(sale_date) AS t FROM v_sales_enriched")
                .query((rs, n) -> rs.getObject("f", LocalDate.class) == null ? null
                        : new Period(rs.getObject("f", LocalDate.class), rs.getObject("t", LocalDate.class)))
                .optional().orElse(null);
    }
}
