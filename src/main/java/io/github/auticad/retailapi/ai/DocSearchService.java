package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.config.AiConfig;
import io.github.auticad.retailapi.config.AppProperties;
import io.github.auticad.retailapi.rag.DocIndexer;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Ricerca per somiglianza nei documenti aziendali: nessun testo generato, il modello fa solo l'embedding della domanda.
 * Usa il VectorStore di sola lettura. La domanda non viene registrata. Sotto la soglia di somiglianza non restituisce nulla.
 */
@Service
public class DocSearchService {

    public static final int MIN_QUERY = 3;
    public static final int MAX_QUERY = 200;
    static final int MAX_EXCERPT = 400;

    public record Hit(String source, double similarityPct, String excerpt) {
    }

    private final VectorStore readOnlyStore;
    private final ModelGateway gateway;
    private final UsageLimiter limiter;
    private final DocIndexer indexer;
    private final AppProperties.Rag rag;

    public DocSearchService(@Qualifier(AiConfig.READ_ONLY_STORE) VectorStore readOnlyStore, ModelGateway gateway, UsageLimiter limiter,
                            DocIndexer indexer, AppProperties props) {
        this.readOnlyStore = readOnlyStore;
        this.gateway = gateway;
        this.limiter = limiter;
        this.indexer = indexer;
        this.rag = props.rag();
    }

    public List<Hit> search(String username, String query) {
        String q = query == null ? "" : query.strip();
        if (q.length() < MIN_QUERY || q.length() > MAX_QUERY) {
            throw new IllegalArgumentException("scrivi una ricerca da " + MIN_QUERY + " a " + MAX_QUERY + " caratteri");
        }
        if (indexer.count() == 0) {
            throw new IllegalStateException("nessun documento è stato indicizzato: un amministratore deve eseguire «Indicizza i documenti»");
        }
        return limiter.job(username, UsageLimiter.AI_JOB, () -> {
            List<Document> docs = gateway.call("ricerca nei documenti", () -> readOnlyStore.similaritySearch(
                    SearchRequest.builder().query(q).topK(rag.topK()).similarityThreshold(rag.minScore()).build()));
            if (docs == null) {
                return List.<Hit>of();
            }
            return docs.stream().map(d -> new Hit(String.valueOf(d.getMetadata().getOrDefault("source", "documento")),
                    Math.round((d.getScore() == null ? 0 : d.getScore()) * 1000) / 10.0, excerpt(d.getText()))).toList();
        });
    }

    static String excerpt(String text) {
        String one = text == null ? "" : text.replaceAll("\\s+", " ").strip();
        return one.length() <= MAX_EXCERPT ? one : one.substring(0, MAX_EXCERPT - 1) + "…";
    }
}
