package io.github.auticad.retailapi.ai;

import org.springframework.ai.document.Document;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * Ricerca semantica nei documenti aziendali già indicizzati. Usa il VectorStore di sola lettura:
 * chi risponde non può modificare l'indice. Sotto la soglia di somiglianza non restituisce niente,
 * così il modello non riceve frammenti a caso da cui «inventare» una regola.
 */
public class DocTools {

    private final VectorStore readOnlyStore;
    private final Evidence evidence;
    private final int topK;
    private final double minScore;
    private final BooleanSupplier indexed;

    public DocTools(VectorStore readOnlyStore, Evidence evidence, int topK, double minScore, BooleanSupplier indexed) {
        this.readOnlyStore = readOnlyStore;
        this.evidence = evidence;
        this.topK = topK;
        this.minScore = minScore;
        this.indexed = indexed;
    }

    @Tool(description = "Cerca nei documenti aziendali (resi, sconti, orari, inventario, trasferimenti, privacy, cassa, promozioni) "
            + "i passaggi che rispondono alla domanda. Restituisce i testi con il nome del documento.")
    public String search_company_docs(@ToolParam(description = "la domanda o le parole chiave, in italiano") String query) {
        evidence.call();
        if (!indexed.getAsBoolean()) {
            return "Nessun documento è stato indicizzato: un amministratore deve eseguire «Indicizza i documenti» dal menu.";
        }
        List<Document> hits = readOnlyStore.similaritySearch(
                SearchRequest.builder().query(query).topK(topK).similarityThreshold(minScore).build());
        if (hits == null || hits.isEmpty()) {
            return "Nessun documento pertinente.";
        }
        return hits.stream().map(d -> {
            String source = String.valueOf(d.getMetadata().getOrDefault("source", "documento"));
            evidence.source(source);
            evidence.textNumbers(d.getText());
            return "[" + source + "]\n" + d.getText();
        }).collect(Collectors.joining("\n---\n"));
    }
}
