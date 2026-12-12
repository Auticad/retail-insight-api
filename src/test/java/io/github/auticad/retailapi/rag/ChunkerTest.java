package io.github.auticad.retailapi.rag;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChunkerTest {

    @Test
    void aShortDocumentIsOneChunkWithItsTitle() {
        List<Chunk> chunks = new Chunker().split("a.md", "# Orari\nAperto dal lunedì al sabato.\nChiuso la domenica.\n");
        assertEquals(1, chunks.size());
        assertEquals("Orari", chunks.get(0).title());
        assertEquals("Aperto dal lunedì al sabato.\nChiuso la domenica.", chunks.get(0).text());
        assertEquals("Orari\nAperto dal lunedì al sabato.\nChiuso la domenica.", chunks.get(0).embeddingText());
        assertEquals(0, chunks.get(0).index());
        assertEquals("a.md", chunks.get(0).source());
    }

    @Test
    void aLongDocumentIsCutOnLineBoundariesWithinTheLimit() {
        StringBuilder text = new StringBuilder("# Regole\n");
        for (int i = 1; i <= 12; i++) {
            text.append("Regola numero ").append(i).append(": questa riga è lunga abbastanza da riempire il frammento.\n");
        }
        List<Chunk> chunks = new Chunker(200, 60).split("r.md", text.toString());
        assertTrue(chunks.size() > 2);
        for (Chunk c : chunks) {
            assertTrue(c.text().length() <= 200, "frammento troppo lungo: " + c.text().length());
            assertTrue(c.text().lines().allMatch(l -> l.startsWith("Regola numero")), "righe tagliate a metà: " + c.text());
        }
        for (int i = 0; i < chunks.size(); i++) {
            assertEquals(i, chunks.get(i).index());
        }
    }

    @Test
    void consecutiveChunksShareTheirBoundaryLine() {
        StringBuilder text = new StringBuilder("# Regole\n");
        for (int i = 1; i <= 8; i++) {
            text.append("Riga ").append(i).append(" con un po' di testo per arrivare a una quarantina di caratteri.\n");
        }
        List<Chunk> chunks = new Chunker(200, 90).split("r.md", text.toString());
        for (int i = 1; i < chunks.size(); i++) {
            String lastOfPrevious = chunks.get(i - 1).text().lines().reduce((a, b) -> b).orElseThrow();
            assertTrue(chunks.get(i).text().startsWith(lastOfPrevious), "manca la sovrapposizione al frammento " + i);
        }
    }

    @Test
    void everyLineOfTheDocumentEndsUpInSomeChunk() {
        String doc = "# T\nuno uno uno uno uno uno uno uno uno uno uno uno\ndue due due due due due due due due due due\n"
                + "tre tre tre tre tre tre tre tre tre tre tre tre tre\nquattro quattro quattro quattro quattro quattro\n";
        List<Chunk> chunks = new Chunker(120, 40).split("x.md", doc);
        String all = String.join("\n", chunks.stream().map(Chunk::text).toList());
        for (String line : doc.lines().filter(l -> !l.startsWith("#")).toList()) {
            assertTrue(all.contains(line), "riga persa: " + line);
        }
    }

    @Test
    void aTitleChangeStartsANewChunk() {
        List<Chunk> chunks = new Chunker().split("d.md", "# Primo\nA.\n# Secondo\nB.\n");
        assertEquals(List.of("Primo", "Secondo"), chunks.stream().map(Chunk::title).toList());
    }

    @Test
    void aVeryLongLineIsSplitOnSentencesAndThenOnWords() {
        String sentence = "Questa è una frase abbastanza lunga da non entrare in un solo pezzo piccolo. ";
        List<Chunk> chunks = new Chunker(100, 20).split("l.md", sentence.repeat(5));
        assertTrue(chunks.size() >= 4);
        assertTrue(chunks.stream().allMatch(c -> c.text().length() <= 100));
        String giant = "x".repeat(250);
        assertTrue(new Chunker(100, 20).split("g.md", giant).stream().allMatch(c -> c.text().length() <= 100));
    }

    @Test
    void repeatedContentIsNeverMistakenForOverlapAndDropped() {
        // il vecchio controllo «il frammento è la coda del precedente» scartava testo nuovo ma uguale a quello già visto
        List<Chunk> chunks = new Chunker(100, 20).split("g.md", "z".repeat(250));
        assertEquals(250, chunks.stream().mapToInt(c -> c.text().length()).sum());
        assertTrue(chunks.stream().allMatch(c -> c.text().length() <= 100));
        List<Chunk> withHeading = new Chunker(100, 20).split("g.md", "# T\nuno due tre\nquattro cinque sei\n" + "z".repeat(150));
        assertEquals(150, withHeading.stream().flatMap(c -> c.text().lines()).filter(l -> l.startsWith("z")).mapToInt(String::length).sum());
        assertTrue(withHeading.stream().allMatch(c -> c.text().length() <= 100), "la sovrapposizione non fa superare il limite");
    }

    @Test
    void emptyDocumentsProduceNoChunks() {
        assertTrue(new Chunker().split("e.md", "\n\n  \n").isEmpty());
        assertTrue(new Chunker().split("e.md", "# Solo titolo\n").isEmpty());
    }

    @Test
    void invalidSettingsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> new Chunker(10, 0));
        assertThrows(IllegalArgumentException.class, () -> new Chunker(200, 150));
        assertThrows(IllegalArgumentException.class, () -> new Chunker(200, -1));
    }

    @Test
    void theCompanyDocumentsGiveTwelveChunksAndLoseNoLine() throws Exception {
        int total = 0;
        try (var files = Files.list(Path.of("knowledge/company"))) {
            for (Path p : files.sorted().toList()) {
                String doc = Files.readString(p);
                List<Chunk> chunks = new Chunker().split(p.getFileName().toString(), doc);
                total += chunks.size();
                String all = String.join("\n", chunks.stream().map(Chunk::text).toList());
                for (String line : doc.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).toList()) {
                    assertTrue(all.contains(line.strip()), p + ": riga persa: " + line);
                }
            }
        }
        assertEquals(12, total);
    }
}
