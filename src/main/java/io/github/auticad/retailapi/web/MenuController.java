package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.data.SalesStore;
import io.github.auticad.retailapi.domain.model.Product;
import io.github.auticad.retailapi.domain.model.Store;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Le voci del menu (le 21 della guida F più le otto aggiunte), descritte come dati: il front-end costruisce da qui i tasti e i moduli,
 * senza una pagina scritta a mano per ogni voce. Anche i valori proposti (date, SKU, negozi) arrivano dal server.
 */
@RestController
@RequestMapping("/api")
public class MenuController {

    public record Option(String value, String label) {
    }

    /** type: text | textarea | number | date | month | select. in: query | path | body. */
    public record Param(String name, String label, String type, boolean required, String defaultValue, String in, List<Option> options) {
    }

    public record Action(String label, String method, String path, boolean adminOnly, boolean download, List<Param> params) {
    }

    /**
     * id: codice numerico stabile, usato da test e documentazione ma non mostrato; key: nome breve usato nell'indirizzo e per le icone.
     * kind: view (risultato in tabella) | chat. group: Analisi | Prodotti | Operazioni | Intelligenza artificiale | Amministrazione.
     */
    public record MenuItem(int id, String key, String title, String group, String summary, boolean ai, String kind, List<Action> actions) {
    }

    public record Menu(String periodFrom, String periodTo, String source, List<MenuItem> items) {
    }

    private final SalesStore store;

    public MenuController(SalesStore store) {
        this.store = store;
    }

    @GetMapping("/menu")
    public Menu menu() {
        SalesStore.Snapshot s = store.current();
        LocalDate first = s.analytics().firstDate().orElse(store.today().minusMonths(1).withDayOfMonth(1));
        LocalDate last = s.analytics().lastDate().orElse(store.today());
        YearMonth lastMonth = YearMonth.from(last);
        String f = lastMonth.atDay(1).toString();
        String t = lastMonth.atEndOfMonth().toString();
        YearMonth prev = lastMonth.minusMonths(1);
        List<Option> skus = store.products().findAll().stream().map((Product p) -> new Option(p.getSku(), p.getSku() + " · " + p.getName())).toList();
        List<Option> stores = store.stores().findAll().stream().map((Store x) -> new Option(x.getId(), x.getId() + " · " + x.getName())).toList();

        List<MenuItem> items = new ArrayList<>();
        // --- Analisi ---
        items.add(view(4, "report-settimanale", "Report settimanale", "Analisi", "Pezzi venduti per negozio e giorno della settimana.", false,
                get("Mostra", "/api/reports/weekly", opt(new Param("date", "Un giorno della settimana (vuoto = ultima settimana intera)", "date", false, "", "query", null)))));
        items.add(view(5, "fatturato-per-negozio", "Fatturato per negozio", "Analisi", "Fatturato, margine ed euro al mq in un periodo.", false,
                get("Mostra", "/api/reports/by-store", date("from", "Dal", f), date("to", "Al", t))));
        items.add(view(6, "classifica-prodotti", "Classifica prodotti", "Analisi", "I prodotti migliori per fatturato, margine o pezzi.", false,
                get("Mostra", "/api/reports/top-products", date("from", "Dal", f), date("to", "Al", t),
                        select("metric", "Criterio", List.of(new Option("REVENUE", "Fatturato"), new Option("MARGIN", "Margine"), new Option("QUANTITY", "Pezzi")), "query"),
                        num("limit", "Quanti (1-12)", "5"))));
        items.add(view(7, "margine-per-categoria", "Margine per categoria", "Analisi", "Fatturato e margine di ogni categoria.", false,
                get("Mostra", "/api/reports/by-category", date("from", "Dal", f), date("to", "Al", t))));
        items.add(view(8, "confronto-periodi", "Confronto tra due periodi", "Analisi", "Variazione del fatturato per negozio, anche a parità di perimetro (LFL).", false,
                get("Confronta due periodi", "/api/reports/compare", date("from1", "Periodo 1, dal", prev.atDay(1).toString()), date("to1", "Periodo 1, al", prev.atEndOfMonth().toString()),
                        date("from2", "Periodo 2, dal", f), date("to2", "Periodo 2, al", t)),
                get("Confronto LFL con l'anno prima", "/api/reports/lfl", date("from", "Dal", f), date("to", "Al", t))));
        items.add(view(12, "meteo-e-vendite", "Meteo e vendite", "Analisi", "Incasso nei giorni di pioggia e in quelli asciutti (dati Open-Meteo).", false,
                get("Analizza", "/api/weather/impact", select("store", "Negozio", stores, "query"),
                        new Param("month", "Mese", "month", true, prev.toString(), "query", null))));
        items.add(view(15, "analisi-database", "Analisi dal database", "Analisi", "Query SQL fisse eseguite direttamente dal database.", false,
                get("Esegui", "/api/db/analysis", select("type", "Analisi", List.of(new Option("revenue-by-store-month", "Fatturato per negozio e mese"),
                                new Option("top-margin", "Prodotti per margine"), new Option("margin-by-category", "Margine per categoria"),
                                new Option("month-over-month", "Variazione mensile e classifica")), "query"),
                        opt(new Param("from", "Dal (facoltativo)", "date", false, "", "query", null)),
                        opt(new Param("to", "Al (facoltativo)", "date", false, "", "query", null)), num("limit", "Quanti (1-12)", "5"))));
        // --- Prodotti ---
        items.add(view(1, "catalogo", "Catalogo prodotti", "Prodotti", "Elenco dei prodotti con prezzo di oggi, margine e scorte.", false,
                get("Mostra", "/api/catalog")));
        items.add(view(2, "kpi-prodotto", "KPI di un prodotto", "Prodotti", "Fatturato e margine per un numero di pezzi.", false,
                get("Calcola", "/api/products/{sku}/kpi", select("sku", "Prodotto", skus, "path"), num("quantity", "Pezzi", "10"))));
        items.add(view(3, "sconto-scontrino", "Sconto su uno scontrino", "Prodotti", "Fascia di sconto e importo da pagare.", false,
                get("Calcola", "/api/discount", num("amount", "Importo in euro", "250"))));
        items.add(view(9, "simulatore-promozioni", "Simulatore di promozioni", "Prodotti", "Confronta le promozioni su un prodotto.", false,
                get("Simula", "/api/promotions/simulate", select("sku", "Prodotto", skus, "query"), num("quantity", "Pezzi", "3"))));
        items.add(view(22, "calcolatrice", "Calcolatrice commerciale", "Prodotti", "Margine, prezzo per un margine voluto, IVA e sconti.", false,
                get("Margine di un prodotto", "/api/calc/margin", num("cost", "Costo di acquisto (€)", "60"), num("price", "Prezzo di vendita (€)", "100")),
                get("Prezzo per un margine voluto", "/api/calc/price", num("cost", "Costo di acquisto (€)", "60"), num("margin", "Margine voluto sul prezzo (%)", "40")),
                get("IVA", "/api/calc/vat", num("amount", "Importo (€)", "100"),
                        select("rate", "Aliquota", List.of(new Option("22", "22%"), new Option("10", "10%"), new Option("5", "5%"), new Option("4", "4%")), "query"),
                        select("base", "L'importo è", List.of(new Option("NET", "senza IVA (aggiungi l'IVA)"), new Option("GROSS", "con IVA (scorpora l'IVA)")), "query")),
                get("Sconto", "/api/calc/discount", num("price", "Prezzo (€)", "100"), num("pct", "Sconto (%)", "20"))));
        items.add(view(24, "soglia-riordino", "Soglia di riordino", "Prodotti", "Giorni di scorta di ogni prodotto e pezzi da ordinare.", false,
                get("Mostra", "/api/reports/reorder", num("days", "Vendite degli ultimi (giorni, 7-90)", "30"), num("target", "Scorta voluta (giorni, 7-60)", "14"))));
        // --- Operazioni ---
        items.add(view(10, "vendita-banco", "Vendita al banco", "Operazioni", "Registra una vendita e scala le scorte (solo amministratori).", false,
                post("Registra vendita", "/api/pos/sale", true, select("sku", "Prodotto", skus, "body"), body(num("quantity", "Pezzi", "1")))));
        items.add(view(11, "esporta-csv", "Esporta in CSV", "Operazioni", "Scarica un file CSV apribile con Excel.", false,
                new Action("Scarica", "GET", "/api/reports/export", false, true, List.of(
                        select("kind", "Contenuto", List.of(new Option("stores", "Negozi"), new Option("categories", "Categorie")), "query"),
                        date("from", "Dal", f), date("to", "Al", t)))));
        items.add(view(23, "bacheca", "Bacheca avvisi", "Operazioni", "Comunicazioni interne: tutti leggono, gli amministratori pubblicano.", false,
                get("Mostra gli avvisi", "/api/board"),
                post("Pubblica un avviso", "/api/board", true, text("title", "Titolo", "body", true), area("body", "Testo (max 600 caratteri)", "body", true),
                        select("level", "Livello", List.of(new Option("INFO", "Informazione"), new Option("IMPORTANTE", "Importante")), "body"),
                        new Param("expiresOn", "Scade il (facoltativo)", "date", false, "", "body", null)),
                delete("Elimina un avviso", "/api/board/{id}", new Param("id", "Codice dell'avviso", "number", true, "", "path", null))));
        // --- Intelligenza artificiale ---
        items.add(new MenuItem(21, "assistente", "Assistente su dati e documenti", "Intelligenza artificiale",
                "Risponde su vendite e regole aziendali; rifiuta tutto il resto.", true, "chat", List.of()));
        items.add(new MenuItem(19, "agente", "Agente conversazionale", "Intelligenza artificiale",
                "Chatbot con strumenti di sola lettura, memoria della conversazione e preferenze.", true, "chat", List.of()));
        items.add(view(26, "briefing", "Briefing del giorno", "Intelligenza artificiale", "Come è andato l'ultimo giorno, in poche righe, con cifre controllate.", true,
                post("Genera il briefing", "/api/ai/briefing", false)));
        items.add(view(27, "anomalie", "Anomalie nelle vendite", "Intelligenza artificiale", "I giorni in cui un negozio ha incassato molto più o meno del solito.", true,
                get("Mostra le anomalie", "/api/reports/outliers", num("days", "Ultimi giorni (7-90)", "30")),
                post("Commenta con l'AI", "/api/ai/outliers", false, body(num("days", "Ultimi giorni (7-90)", "30")))));
        items.add(view(28, "cerca-documenti", "Cerca nei documenti", "Intelligenza artificiale", "Trova i passaggi dei documenti aziendali più vicini a ciò che cerchi.", true,
                post("Cerca", "/api/ai/doc-search", false, text("query", "Che cosa cerchi (3-200 caratteri)", "body", true))));
        items.add(view(29, "bozza-avviso", "Bozza di avviso", "Intelligenza artificiale", "Prepara titolo e testo di un avviso da rileggere e pubblicare (solo amministratori).", true,
                post("Prepara la bozza", "/api/ai/notice-draft", true, area("topic", "Che cosa deve comunicare l'avviso (5-300 caratteri)", "body", true))));
        items.add(view(16, "commento-kpi", "Commento ai KPI del mese", "Intelligenza artificiale", "Sintesi e punti da verificare, con cifre controllate.", true,
                post("Genera commento", "/api/ai/kpi-comment", false, new Param("month", "Mese (vuoto = ultimo)", "month", false, "", "body", null))));
        items.add(view(18, "report-mensile", "Report mensile", "Intelligenza artificiale", "Report in Markdown con tabella e punti da verificare.", true,
                post("Genera report", "/api/ai/monthly-report", false, new Param("month", "Mese (vuoto = ultimo)", "month", false, "", "body", null))));
        items.add(view(17, "recensioni", "Classifica le recensioni", "Intelligenza artificiale", "Categoria e sentiment di ogni recensione.", true,
                post("Classifica", "/api/ai/reviews", false, new Param("store", "Negozio (vuoto = tutti)", "select", false, "", "body", withEmpty(stores)))));
        // --- Amministrazione ---
        items.add(view(13, "sorgente-dati", "Sorgente dei dati", "Amministrazione", "CSV o database: mostra lo stato o cambia sorgente.", false,
                get("Mostra stato", "/api/source"),
                post("Cambia sorgente", "/api/source", true, select("source", "Sorgente", List.of(new Option("DATABASE", "Database"), new Option("CSV", "File CSV")), "body"))));
        items.add(view(14, "importa-csv", "Importa il CSV nel database", "Amministrazione", "Copia le vendite del CSV nella tabella sales.", false,
                post("Importa", "/api/source/import", true, select("replace", "Modalità", List.of(new Option("false", "Aggiungi"), new Option("true", "Sostituisci tutto")), "body"))));
        items.add(view(20, "indicizza-documenti", "Indicizza i documenti", "Amministrazione", "Calcola gli embedding dei documenti aziendali (solo amministratori).", true,
                post("Indicizza", "/api/docs/index", true)));
        items.add(view(25, "registro-attivita", "Registro attività", "Amministrazione", "Chi ha fatto che cosa: accessi e operazioni sensibili (solo amministratori).", false,
                new Action("Mostra", "GET", "/api/admin/activity", true, false, List.of(num("limit", "Quante righe (1-200)", "50")))));
        return new Menu(first.toString(), last.toString(), s.source().name(), items);
    }

    // --- piccoli costruttori ---------------------------------------------------------------------------------------

    private static MenuItem view(int id, String key, String title, String group, String summary, boolean ai, Action... actions) {
        return new MenuItem(id, key, title, group, summary, ai, "view", List.of(actions));
    }

    private static Action delete(String label, String path, Param... params) {
        return new Action(label, "DELETE", path, true, false, List.of(params));
    }

    private static Param text(String name, String label, String in, boolean required) {
        return new Param(name, label, "text", required, "", in, null);
    }

    private static Param area(String name, String label, String in, boolean required) {
        return new Param(name, label, "textarea", required, "", in, null);
    }

    private static Action get(String label, String path, Param... params) {
        return new Action(label, "GET", path, false, false, List.of(params));
    }

    private static Action post(String label, String path, boolean admin, Param... params) {
        return new Action(label, "POST", path, admin, false, List.of(params));
    }

    private static Param num(String name, String label, String def) {
        return new Param(name, label, "number", true, def, "query", null);
    }

    private static Param date(String name, String label, String def) {
        return new Param(name, label, "date", true, def, "query", null);
    }

    private static Param select(String name, String label, List<Option> options, String in) {
        return new Param(name, label, "select", true, options.isEmpty() ? "" : options.getFirst().value(), in, options);
    }

    private static Param body(Param p) {
        return new Param(p.name(), p.label(), p.type(), p.required(), p.defaultValue(), "body", p.options());
    }

    private static Param opt(Param p) {
        return p;
    }

    private static List<Option> withEmpty(List<Option> options) {
        List<Option> out = new ArrayList<>();
        out.add(new Option("", "Tutti i negozi"));
        out.addAll(options);
        return out;
    }
}
