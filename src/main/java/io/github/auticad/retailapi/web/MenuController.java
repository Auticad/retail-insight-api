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
 * Le 21 voci del menu della console, descritte come dati: il front-end costruisce da qui i tasti e i moduli,
 * senza una pagina scritta a mano per ogni voce. Anche i valori proposti (date, SKU, negozi) arrivano dal server.
 */
@RestController
@RequestMapping("/api")
public class MenuController {

    public record Option(String value, String label) {
    }

    /** type: text | number | date | month | select. in: query | path | body. */
    public record Param(String name, String label, String type, boolean required, String defaultValue, String in, List<Option> options) {
    }

    public record Action(String label, String method, String path, boolean adminOnly, boolean download, List<Param> params) {
    }

    /** kind: view (risultato in tabella) | chat. group: Prodotti | Report | Operazioni | Dati | Intelligenza artificiale. */
    public record MenuItem(int id, String title, String group, String summary, boolean ai, String kind, List<Action> actions) {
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
        items.add(view(1, "Catalogo prodotti", "Prodotti", "Elenco dei prodotti con prezzo di oggi, margine e scorte.", false,
                get("Mostra", "/api/catalog")));
        items.add(view(2, "KPI di un prodotto", "Prodotti", "Fatturato e margine per un numero di pezzi.", false,
                get("Calcola", "/api/products/{sku}/kpi", select("sku", "Prodotto", skus, "path"), num("quantity", "Pezzi", "10"))));
        items.add(view(3, "Sconto su uno scontrino", "Prodotti", "Fascia di sconto e importo da pagare.", false,
                get("Calcola", "/api/discount", num("amount", "Importo in euro", "250"))));
        items.add(view(4, "Report settimanale", "Report", "Pezzi venduti per negozio e giorno della settimana.", false,
                get("Mostra", "/api/reports/weekly", opt(new Param("date", "Un giorno della settimana (vuoto = ultima settimana intera)", "date", false, "", "query", null)))));
        items.add(view(5, "Fatturato per negozio", "Report", "Fatturato, margine ed euro al mq in un periodo.", false,
                get("Mostra", "/api/reports/by-store", date("from", "Dal", f), date("to", "Al", t))));
        items.add(view(6, "Classifica prodotti", "Report", "I prodotti migliori per fatturato, margine o pezzi.", false,
                get("Mostra", "/api/reports/top-products", date("from", "Dal", f), date("to", "Al", t),
                        select("metric", "Criterio", List.of(new Option("REVENUE", "Fatturato"), new Option("MARGIN", "Margine"), new Option("QUANTITY", "Pezzi")), "query"),
                        num("limit", "Quanti (1-12)", "5"))));
        items.add(view(7, "Margine per categoria", "Report", "Fatturato e margine di ogni categoria.", false,
                get("Mostra", "/api/reports/by-category", date("from", "Dal", f), date("to", "Al", t))));
        items.add(view(8, "Confronto tra due periodi", "Report", "Variazione del fatturato di ogni negozio.", false,
                get("Confronta", "/api/reports/compare", date("from1", "Periodo 1, dal", prev.atDay(1).toString()), date("to1", "Periodo 1, al", prev.atEndOfMonth().toString()),
                        date("from2", "Periodo 2, dal", f), date("to2", "Periodo 2, al", t))));
        items.add(view(9, "Simulatore di promozioni", "Prodotti", "Confronta le promozioni su un prodotto.", false,
                get("Simula", "/api/promotions/simulate", select("sku", "Prodotto", skus, "query"), num("quantity", "Pezzi", "3"))));
        items.add(view(10, "Vendita al banco", "Operazioni", "Registra una vendita e scala le scorte (solo amministratori).", false,
                post("Registra vendita", "/api/pos/sale", true, select("sku", "Prodotto", skus, "body"), body(num("quantity", "Pezzi", "1")))));
        items.add(view(11, "Esporta in CSV", "Operazioni", "Scarica un file CSV apribile con Excel.", false,
                new Action("Scarica", "GET", "/api/reports/export", false, true, List.of(
                        select("kind", "Contenuto", List.of(new Option("stores", "Negozi"), new Option("categories", "Categorie")), "query"),
                        date("from", "Dal", f), date("to", "Al", t)))));
        items.add(view(12, "Meteo e vendite", "Dati", "Incasso nei giorni di pioggia e in quelli asciutti (dati Open-Meteo).", false,
                get("Analizza", "/api/weather/impact", select("store", "Negozio", stores, "query"),
                        new Param("month", "Mese", "month", true, prev.toString(), "query", null))));
        items.add(view(13, "Sorgente dei dati", "Dati", "CSV o database: mostra lo stato o cambia sorgente.", false,
                get("Mostra stato", "/api/source"),
                post("Cambia sorgente", "/api/source", true, select("source", "Sorgente", List.of(new Option("DATABASE", "Database"), new Option("CSV", "File CSV")), "body"))));
        items.add(view(14, "Importa il CSV nel database", "Dati", "Copia le vendite del CSV nella tabella sales.", false,
                post("Importa", "/api/source/import", true, select("replace", "Modalità", List.of(new Option("false", "Aggiungi"), new Option("true", "Sostituisci tutto")), "body"))));
        items.add(view(15, "Analisi dal database", "Dati", "Query SQL fisse eseguite direttamente dal database.", false,
                get("Esegui", "/api/db/analysis", select("type", "Analisi", List.of(new Option("revenue-by-store-month", "Fatturato per negozio e mese"),
                                new Option("top-margin", "Prodotti per margine"), new Option("margin-by-category", "Margine per categoria"),
                                new Option("month-over-month", "Variazione mensile e classifica")), "query"),
                        opt(new Param("from", "Dal (facoltativo)", "date", false, "", "query", null)),
                        opt(new Param("to", "Al (facoltativo)", "date", false, "", "query", null)), num("limit", "Quanti (1-12)", "5"))));
        items.add(view(16, "Commento ai KPI del mese", "Intelligenza artificiale", "Sintesi e punti da verificare, con cifre controllate.", true,
                post("Genera commento", "/api/ai/kpi-comment", false, new Param("month", "Mese (vuoto = ultimo)", "month", false, "", "body", null))));
        items.add(view(17, "Classifica le recensioni", "Intelligenza artificiale", "Categoria e sentiment di ogni recensione.", true,
                post("Classifica", "/api/ai/reviews", false, new Param("store", "Negozio (vuoto = tutti)", "select", false, "", "body", withEmpty(stores)))));
        items.add(view(18, "Report mensile", "Intelligenza artificiale", "Report in Markdown con tabella e punti da verificare.", true,
                post("Genera report", "/api/ai/monthly-report", false, new Param("month", "Mese (vuoto = ultimo)", "month", false, "", "body", null))));
        items.add(new MenuItem(19, "Agente conversazionale", "Intelligenza artificiale",
                "Chatbot con strumenti di sola lettura, memoria della conversazione e preferenze.", true, "chat", List.of()));
        items.add(view(20, "Indicizza i documenti", "Operazioni", "Calcola gli embedding dei documenti aziendali (solo amministratori).", true,
                post("Indicizza", "/api/docs/index", true)));
        items.add(new MenuItem(21, "Assistente su dati e documenti", "Intelligenza artificiale",
                "Risponde su vendite e regole aziendali; rifiuta tutto il resto.", true, "chat", List.of()));
        return new Menu(first.toString(), last.toString(), s.source().name(), items);
    }

    // --- piccoli costruttori ---------------------------------------------------------------------------------------

    private static MenuItem view(int id, String title, String group, String summary, boolean ai, Action... actions) {
        return new MenuItem(id, title, group, summary, ai, "view", List.of(actions));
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
