package io.github.auticad.retailapi.util;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Predicate;

/**
 * Riesegue un'azione che può fallire per cause temporanee (rete, servizio sovraccarico),
 * raddoppiando l'attesa a ogni tentativo fino a un tetto.
 *
 * Le eccezioni dei tentativi precedenti restano allegate a quella finale come «suppressed»:
 * nello stack trace si vede tutta la storia, non solo l'ultimo errore.
 */
public final class Retry {

    /** Tetto dell'attesa tra due tentativi: con il raddoppio puro i ritardi crescerebbero senza limite. */
    public static final long MAX_DELAY_MS = 60_000;

    /** Pausa tra due tentativi; è un'interfaccia perché i test non devono aspettare davvero. */
    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private Retry() {
    }

    /** Riprova su qualunque eccezione, con attese reali. */
    public static <T> T retry(Callable<T> action, int maxAttempts, long initialDelayMs) throws Exception {
        return retry(action, maxAttempts, initialDelayMs, e -> true, Thread::sleep);
    }

    /**
     * @param retryable decide se un'eccezione merita un nuovo tentativo; se risponde false l'eccezione
     *                  viene rilanciata subito (per esempio un 404 non migliora ripetendo la richiesta)
     * @param sleeper   come attendere tra un tentativo e l'altro
     * @throws Exception l'ultima eccezione, con le precedenti come suppressed
     */
    public static <T> T retry(Callable<T> action, int maxAttempts, long initialDelayMs,
                              Predicate<? super Exception> retryable, Sleeper sleeper) throws Exception {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts deve essere almeno 1: " + maxAttempts);
        }
        if (initialDelayMs < 0) {
            throw new IllegalArgumentException("attesa negativa: " + initialDelayMs);
        }
        List<Exception> previous = new ArrayList<>();
        long delay = initialDelayMs;
        for (int attempt = 1; ; attempt++) {
            try {
                return action.call();
            } catch (Exception e) {
                if (attempt >= maxAttempts || !retryable.test(e)) {
                    // la storia resta piatta: i fallimenti precedenti sono allegati all'ultimo, in ordine
                    for (Exception earlier : previous) {
                        if (earlier != e) {              // addSuppressed(se stessa) lancia un errore
                            e.addSuppressed(earlier);
                        }
                    }
                    throw e;
                }
                previous.add(e);
                sleeper.sleep(delay);
                delay = Math.min(delay * 2, MAX_DELAY_MS);
            }
        }
    }
}
