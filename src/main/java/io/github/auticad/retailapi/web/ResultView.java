package io.github.auticad.retailapi.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Risposta uniforme delle voci del menu: l'interfaccia React sa disegnare una tabella o un testo Markdown
 * senza conoscere la singola voce. I numeri restano numeri (la formattazione in euro e percentuale la fa il browser).
 *
 * @param type     {@code table} oppure {@code markdown}
 * @param notes    avvertenze da mostrare sotto il risultato (dati incompleti, attribuzioni, limiti)
 * @param meta     informazioni tecniche (modello, token, rotta...), mostrate in piccolo
 */
public record ResultView(String type, String title, List<Column> columns, List<Map<String, Object>> rows,
                         String markdown, List<String> notes, Map<String, Object> meta) {

    /** Formati ammessi: text, eur, pct, int, num, date. */
    public record Column(String key, String label, String format) {
        public static Column text(String key, String label) { return new Column(key, label, "text"); }
        public static Column eur(String key, String label) { return new Column(key, label, "eur"); }
        public static Column pct(String key, String label) { return new Column(key, label, "pct"); }
        public static Column integer(String key, String label) { return new Column(key, label, "int"); }
        public static Column num(String key, String label) { return new Column(key, label, "num"); }
    }

    public static ResultView table(String title, List<Column> columns, List<Map<String, Object>> rows, String... notes) {
        return new ResultView("table", title, List.copyOf(columns), List.copyOf(rows), null, List.of(notes), Map.of());
    }

    public static ResultView markdown(String title, String markdown, Map<String, Object> meta, String... notes) {
        return new ResultView("markdown", title, List.of(), List.of(), markdown, List.of(notes), meta);
    }

    /** Coppie etichetta-valore, per i risultati con pochi dati (KPI di un prodotto, sconto, stato della sorgente). */
    public static ResultView pairs(String title, List<Pair> pairs, String... notes) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Pair p : pairs) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", p.label());
            row.put("value", p.value());
            row.put("format", p.format());
            rows.add(row);
        }
        return new ResultView("pairs", title, List.of(), rows, null, List.of(notes), Map.of());
    }

    public record Pair(String label, Object value, String format) {
        public static Pair text(String label, Object value) { return new Pair(label, value, "text"); }
        public static Pair eur(String label, Object value) { return new Pair(label, value, "eur"); }
        public static Pair pct(String label, Object value) { return new Pair(label, value, "pct"); }
        public static Pair integer(String label, Object value) { return new Pair(label, value, "int"); }
    }

    public ResultView withNotes(List<String> more) {
        List<String> all = new ArrayList<>(notes);
        all.addAll(more);
        return new ResultView(type, title, columns, rows, markdown, List.copyOf(all), meta);
    }

    /** Costruisce una riga mantenendo l'ordine di inserimento: {@code row("a", 1, "b", 2)}. */
    public static Map<String, Object> row(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            m.put((String) keyValues[i], keyValues[i + 1]);
        }
        return m;
    }
}
