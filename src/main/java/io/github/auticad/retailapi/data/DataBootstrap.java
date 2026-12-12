package io.github.auticad.retailapi.data;

import io.github.auticad.retailapi.config.AppProperties;
import io.github.auticad.retailapi.domain.source.ImportResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** All'avvio: se la tabella sales è vuota la riempie dal CSV (se previsto), poi carica le vendite in memoria dalla sorgente disponibile. */
@Component
@Order(10)
public class DataBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataBootstrap.class);

    private final AppProperties.Data config;
    private final SalesRepository repository;
    private final SalesStore store;

    public DataBootstrap(AppProperties props, SalesRepository repository, SalesStore store) {
        this.config = props.data();
        this.repository = repository;
        this.store = store;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (config.importOnStart() && repository.count() == 0) {
                ImportResult csv = store.readCsv();
                int written = repository.insertAll(csv.sales(), false);
                log.info("Tabella sales vuota: importate {} vendite da {} ({} righe scartate).", written, store.csvFile(), csv.errors().size());
            }
            if (repository.count() > 0) {
                store.switchTo(SalesStore.Source.DATABASE);
            } else {
                store.switchTo(SalesStore.Source.CSV);
            }
            log.info("Sorgente dati: {} ({} vendite).", store.current().source(), store.current().sales().size());
        } catch (Exception e) {
            // l'applicazione deve partire anche senza dati: le voci di analisi lo spiegano all'utente
            log.warn("Caricamento iniziale delle vendite non riuscito: {}", e.getMessage());
        }
    }
}
