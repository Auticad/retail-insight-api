package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.config.AppProperties;
import io.github.auticad.retailapi.domain.exception.DataImportException;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Voce 17: classificazione delle recensioni in lotti da 10, con output strutturato e validazione di ogni riga.
 * Le recensioni sono dati non fidati: finiscono dentro delimitatori, con i caratteri «&lt;» e «&gt;» neutralizzati.
 */
@Service
public class ReviewService {

    public static final List<String> CATEGORIE = List.of("prodotto", "taglie", "servizio", "prezzo", "consegna", "altro");
    public static final List<String> SENTIMENT = List.of("positivo", "neutro", "negativo");
    static final int BATCH = 10;

    public record Item(String id, String categoria, String sentiment, String motivo) {
    }

    public record Batch(List<Item> classificazioni) {
    }

    public record Result(int total, int unclassified, Map<String, Map<String, Integer>> matrix, List<String> negativeSamples) {
    }

    private final ModelGateway gateway;
    private final UsageLimiter limiter;
    private final AppProperties props;
    private final String system = Prompts.load("review-classifier");

    public ReviewService(ModelGateway gateway, UsageLimiter limiter, AppProperties props) {
        this.gateway = gateway;
        this.limiter = limiter;
        this.props = props;
    }

    public Result classify(String username, String storeId) throws DataImportException {
        List<Review> all = ReviewFile.load(Path.of(props.data().reviewsCsv()));
        List<Review> reviews = storeId == null || storeId.isBlank() ? all
                : all.stream().filter(r -> r.storeId().equalsIgnoreCase(storeId)).toList();
        limiter.consume(username, UsageLimiter.AI_JOB);
        try {
            Map<String, Item> done = new LinkedHashMap<>();
            for (int i = 0; i < reviews.size(); i += BATCH) {
                List<Review> batch = reviews.subList(i, Math.min(reviews.size(), i + BATCH));
                runBatch(batch, done);
                List<Review> missing = batch.stream().filter(r -> !done.containsKey(r.id())).toList();
                if (!missing.isEmpty()) {
                    runBatch(missing, done);             // un solo nuovo tentativo, solo per le righe mancanti o non valide
                }
            }
            return summarize(reviews, done);
        } catch (RuntimeException e) {
            limiter.refund(username, UsageLimiter.AI_JOB);
            throw e;
        }
    }

    private void runBatch(List<Review> batch, Map<String, Item> done) {
        String body = batch.stream().map(r -> "<recensione id=\"" + r.id() + "\">" + QuestionRouter.neutralize(r.text()) + "</recensione>")
                .collect(Collectors.joining("\n"));
        List<Message> messages = List.of(new SystemMessage(system), new UserMessage(body));
        Batch result = gateway.structured(messages, Batch.class);
        Set<String> expected = batch.stream().map(Review::id).collect(Collectors.toSet());
        if (result.classificazioni() == null) {
            return;
        }
        for (Item item : result.classificazioni()) {
            if (item != null && expected.contains(item.id())
                    && item.categoria() != null && CATEGORIE.contains(item.categoria().strip().toLowerCase())
                    && item.sentiment() != null && SENTIMENT.contains(item.sentiment().strip().toLowerCase())) {
                done.putIfAbsent(item.id(), new Item(item.id(), item.categoria().strip().toLowerCase(),
                        item.sentiment().strip().toLowerCase(), MarkdownSanitizer.clean(item.motivo())));
            }
        }
    }

    private Result summarize(List<Review> reviews, Map<String, Item> done) {
        Map<String, Map<String, Integer>> matrix = new LinkedHashMap<>();
        for (String c : CATEGORIE) {
            Map<String, Integer> row = new LinkedHashMap<>();
            SENTIMENT.forEach(s -> row.put(s, 0));
            matrix.put(c, row);
        }
        List<String> negatives = new ArrayList<>();
        for (Review r : reviews) {
            Item item = done.get(r.id());
            if (item == null) {
                continue;
            }
            matrix.get(item.categoria()).merge(item.sentiment(), 1, Integer::sum);
            if ("negativo".equals(item.sentiment()) && negatives.size() < 5) {
                negatives.add(r.id() + " (" + r.storeId() + ", " + item.categoria() + "): " + item.motivo());
            }
        }
        return new Result(reviews.size(), reviews.size() - done.size(), matrix, negatives);
    }
}
