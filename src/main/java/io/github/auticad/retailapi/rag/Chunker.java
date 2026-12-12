package io.github.auticad.retailapi.rag;

import java.util.ArrayList;
import java.util.List;

/**
 * Divide un documento in frammenti che stiano in un vettore con un solo argomento ciascuno.
 *
 * Regole: si taglia sui confini naturali (le righe, poi le frasi), mai a metà parola se si può evitare; un titolo
 * Markdown ({@code # ...}) non è un frammento ma l'intestazione dei frammenti che seguono; i frammenti consecutivi
 * condividono qualche riga finale (sovrapposizione), così una regola a cavallo del taglio compare intera almeno una volta.
 * La dimensione è in caratteri, non in token: più semplice da spiegare e da provare, e per l'italiano un token vale circa 4 caratteri.
 */
public final class Chunker {

    public static final int DEFAULT_MAX_CHARS = 400;
    public static final int DEFAULT_OVERLAP_CHARS = 100;

    private final int maxChars;
    private final int overlapChars;

    public Chunker() {
        this(DEFAULT_MAX_CHARS, DEFAULT_OVERLAP_CHARS);
    }

    public Chunker(int maxChars, int overlapChars) {
        if (maxChars < 50) {
            throw new IllegalArgumentException("maxChars troppo piccolo: " + maxChars + " (almeno 50)");
        }
        if (overlapChars < 0 || overlapChars >= maxChars / 2) {
            throw new IllegalArgumentException("la sovrapposizione deve essere tra 0 e metà di maxChars: " + overlapChars);
        }
        this.maxChars = maxChars;
        this.overlapChars = overlapChars;
    }

    public List<Chunk> split(String source, String document) {
        List<Chunk> chunks = new ArrayList<>();
        String title = "";
        List<String> current = new ArrayList<>();
        int length = 0;
        int fresh = 0;                       // righe nuove nel frammento in costruzione (le altre sono la sovrapposizione)
        for (String raw : document.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("#")) {
                if (fresh > 0) {
                    chunks.add(new Chunk(source, chunks.size(), title, String.join("\n", current)));
                }
                current = new ArrayList<>();
                length = 0;
                fresh = 0;
                title = line.replaceFirst("^#+\\s*", "");
                continue;
            }
            for (String unit : units(line)) {
                if (!current.isEmpty() && length + unit.length() + 1 > maxChars) {
                    if (fresh > 0) {
                        chunks.add(new Chunk(source, chunks.size(), title, String.join("\n", current)));
                    }
                    current = fresh > 0 ? overlap(current) : new ArrayList<>();
                    length = current.stream().mapToInt(s -> s.length() + 1).sum();
                    fresh = 0;
                    if (!current.isEmpty() && length + unit.length() + 1 > maxChars) {
                        current = new ArrayList<>();       // la sovrapposizione non deve far superare il limite
                        length = 0;
                    }
                }
                current.add(unit);
                length += unit.length() + 1;
                fresh++;
            }
        }
        if (fresh > 0) {
            chunks.add(new Chunk(source, chunks.size(), title, String.join("\n", current)));
        }
        return chunks;
    }

    /** Le ultime righe del frammento appena chiuso, fino a overlapChars: aprono il successivo. */
    private List<String> overlap(List<String> closed) {
        List<String> tail = new ArrayList<>();
        int total = 0;
        for (int i = closed.size() - 1; i >= 0; i--) {
            int size = closed.get(i).length() + 1;
            if (total + size > overlapChars) {
                break;
            }
            tail.add(0, closed.get(i));
            total += size;
        }
        return tail;
    }

    /** Una riga che sta nel limite è un'unità; una più lunga si divide per frasi e, se serve, per parole. */
    private List<String> units(String line) {
        if (line.length() <= maxChars) {
            return List.of(line);
        }
        List<String> out = new ArrayList<>();
        StringBuilder piece = new StringBuilder();
        for (String sentence : line.split("(?<=[.!?])\\s+")) {
            for (String part : wordsWithin(sentence)) {
                if (piece.length() > 0 && piece.length() + part.length() + 1 > maxChars) {
                    out.add(piece.toString());
                    piece.setLength(0);
                }
                if (piece.length() > 0) {
                    piece.append(' ');
                }
                piece.append(part);
            }
        }
        if (piece.length() > 0) {
            out.add(piece.toString());
        }
        return out;
    }

    private List<String> wordsWithin(String sentence) {
        if (sentence.length() <= maxChars) {
            return List.of(sentence);
        }
        List<String> out = new ArrayList<>();
        StringBuilder piece = new StringBuilder();
        for (String word : sentence.split("\\s+")) {
            if (piece.length() > 0 && piece.length() + word.length() + 1 > maxChars) {
                out.add(piece.toString());
                piece.setLength(0);
            }
            if (piece.length() > 0) {
                piece.append(' ');
            }
            // una «parola» più lunga del limite (un URL, una stringa senza spazi) si taglia a forza
            while (word.length() > maxChars) {
                out.add(word.substring(0, maxChars));
                word = word.substring(maxChars);
            }
            piece.append(word);
        }
        if (piece.length() > 0) {
            out.add(piece.toString());
        }
        return out;
    }
}
