package io.github.auticad.retailapi.data;

import io.github.auticad.retailapi.config.AppProperties;
import io.github.auticad.retailapi.domain.exception.DataImportException;
import io.github.auticad.retailapi.domain.model.Product;
import io.github.auticad.retailapi.domain.model.Sale;
import io.github.auticad.retailapi.domain.model.Store;
import io.github.auticad.retailapi.domain.repository.Repository;
import io.github.auticad.retailapi.domain.service.SalesAnalytics;
import io.github.auticad.retailapi.domain.source.CsvSalesSource;
import io.github.auticad.retailapi.domain.source.DemoData;
import io.github.auticad.retailapi.domain.source.ImportResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Le vendite su cui lavorano le voci di analisi (4-9, 11, 12), con la sorgente scelta dalla voce 13: CSV oppure database.
 * Anagrafiche e scorte (catalogo, vendita al banco) sono in memoria: si riportano ai valori iniziali a ogni avvio.
 */
@Component
public class SalesStore {

    private static final Logger log = LoggerFactory.getLogger(SalesStore.class);

    public enum Source { CSV, DATABASE }

    /** Foto coerente di vendite e analisi: si sostituisce intera, così chi legge non vede mai metà dell'una e metà dell'altra. */
    public record Snapshot(Source source, List<Sale> sales, SalesAnalytics analytics, String description) {
    }

    private final AppProperties.Data config;
    private final SalesRepository repository;
    private final Clock clock;
    private final Repository<Product, String> products;
    private final Repository<Store, String> stores;
    private volatile Snapshot snapshot;

    public SalesStore(AppProperties props, SalesRepository repository, Clock clock) {
        this.config = props.data();
        this.repository = repository;
        this.clock = clock;
        LocalDate today = today();
        this.products = DemoData.productRepository(today);
        this.stores = DemoData.storeRepository();
        this.snapshot = build(Source.CSV, List.of(), "nessuna vendita caricata");
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public Repository<Product, String> products() {
        return products;
    }

    public Repository<Store, String> stores() {
        return stores;
    }

    public Snapshot current() {
        return snapshot;
    }

    public Path csvFile() {
        return Path.of(config.salesCsv());
    }

    public ImportResult readCsv() throws DataImportException {
        return new CsvSalesSource(csvFile()).read();
    }

    /** Passa alla sorgente indicata. Se è vuota o illeggibile non cambia nulla e spiega perché. */
    public synchronized Snapshot switchTo(Source source) throws DataImportException {
        if (source == Source.CSV) {
            ImportResult csv = readCsv();
            if (csv.sales().isEmpty()) {
                throw new IllegalStateException("il file " + csvFile() + " non contiene vendite valide: sorgente invariata");
            }
            log.info("{} vendite dal CSV, {} righe scartate", csv.sales().size(), csv.errors().size());
            snapshot = build(Source.CSV, csv.sales(), "file " + csvFile());
        } else {
            List<Sale> fromDb = repository.findAll();
            if (fromDb.isEmpty()) {
                throw new IllegalStateException("la tabella sales è vuota: importa prima il CSV con «Importa il CSV nel database». Sorgente invariata");
            }
            snapshot = build(Source.DATABASE, fromDb, "tabella sales di PostgreSQL");
        }
        return snapshot;
    }

    private Snapshot build(Source source, List<Sale> sales, String description) {
        return new Snapshot(source, sales, new SalesAnalytics(sales, products, stores), description);
    }
}
