package io.github.auticad.retailapi.ai;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Che cosa hanno restituito gli strumenti in una richiesta: i numeri e i documenti letti.
 * Una risposta può citare solo questi. Un'istanza per richiesta, mai condivisa tra utenti.
 */
public final class Evidence {

    private final List<Double> numbers = new ArrayList<>();
    private final List<Double> percentages = new ArrayList<>();
    private final Set<String> sources = new LinkedHashSet<>();
    private int toolCalls;

    public synchronized void number(BigDecimal value) {
        if (value != null) {
            numbers.add(value.doubleValue());
        }
    }

    /** Una percentuale restituita da uno strumento: l'unica che una risposta può scrivere seguita da «%». */
    public synchronized void percentage(BigDecimal value) {
        if (value != null) {
            numbers.add(value.doubleValue());
            percentages.add(value.doubleValue());
        }
    }

    /** I numeri scritti in un testo restituito da uno strumento (i documenti): vanno bene sia come cifre sia come percentuali. */
    public synchronized void textNumbers(String text) {
        List<Double> found = NumberGuard.numbersIn(text);
        numbers.addAll(found);
        percentages.addAll(found);
    }

    public synchronized void number(long value) {
        numbers.add((double) value);
    }

    public synchronized void source(String name) {
        sources.add(name);
    }

    public synchronized void call() {
        toolCalls++;
    }

    public synchronized List<Double> numbers() {
        return List.copyOf(numbers);
    }

    public synchronized List<Double> percentages() {
        return List.copyOf(percentages);
    }

    public synchronized Set<String> sources() {
        return Set.copyOf(sources);
    }

    public synchronized int toolCalls() {
        return toolCalls;
    }
}
