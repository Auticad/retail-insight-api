package io.github.auticad.retailapi.rag;

import io.github.auticad.retailapi.ai.AiGuard;
import io.github.auticad.retailapi.ai.UsageLimiter;
import io.github.auticad.retailapi.config.AppProperties;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Voce 20: legge i .md della cartella dei documenti, li spezza (400 caratteri, 100 di sovrapposizione), scarta i frammenti
 * sospetti (ChunkScreen) e li indicizza con gli embedding OpenAI. Gira con l'utente proprietario del database:
 * il chatbot, che usa agent_ro, non può modificare l'indice. L'identificativo di ogni frammento è deterministico,
 * quindi rilanciare l'indicizzazione sostituisce, non duplica.
 */
@Service
public class DocIndexer {

    public record Outcome(int files, int indexed, List<String> rejected) {
    }

    private final VectorStore store;
    private final JdbcClient jdbc;
    private final AppProperties props;
    private final AiGuard guard;
    private final UsageLimiter limiter;
    private final Chunker chunker = new Chunker();

    public DocIndexer(VectorStore store, JdbcClient jdbc, AppProperties props, AiGuard guard, UsageLimiter limiter) {
        this.store = store;
        this.jdbc = jdbc;
        this.props = props;
        this.guard = guard;
        this.limiter = limiter;
    }

    public Outcome index(String username) throws IOException {
        guard.require();
        Path dir = Path.of(props.rag().docsDir());
        if (!Files.isDirectory(dir)) {
            throw new IOException("cartella dei documenti non trovata: " + dir);
        }
        limiter.consume(username, UsageLimiter.INDEX);
        try {
            List<Path> files;
            try (Stream<Path> s = Files.list(dir)) {
                files = s.filter(p -> p.getFileName().toString().endsWith(".md")).sorted().toList();
            }
            List<Document> documents = new ArrayList<>();
            List<String> rejected = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (Path file : files) {
                String name = file.getFileName().toString();
                names.add(name);
                for (Chunk c : chunker.split(name, Files.readString(file, StandardCharsets.UTF_8))) {
                    List<String> reasons = ChunkScreen.check(c.embeddingText());
                    if (!reasons.isEmpty()) {
                        rejected.add(name + " #" + c.index() + ": " + String.join(", ", reasons));
                        continue;
                    }
                    String id = UUID.nameUUIDFromBytes((name + "#" + c.index()).getBytes(StandardCharsets.UTF_8)).toString();
                    documents.add(new Document(id, c.embeddingText(), Map.of("source", name, "chunk", c.index(), "title", c.title())));
                }
            }
            if (!names.isEmpty()) {
                // via i vecchi frammenti dei file riletti: se un documento si accorcia, i frammenti in più non restano
                jdbc.sql("DELETE FROM doc_chunks WHERE metadata ->> 'source' IN (:names)").param("names", names).update();
            }
            if (!documents.isEmpty()) {
                store.add(documents);
            }
            return new Outcome(files.size(), documents.size(), rejected);
        } catch (IOException | RuntimeException e) {
            limiter.refund(username, UsageLimiter.INDEX);
            throw e;
        }
    }

    public int count() {
        return jdbc.sql("SELECT count(*) FROM doc_chunks").query(Integer.class).single();
    }
}
