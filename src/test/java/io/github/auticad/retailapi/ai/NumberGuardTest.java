package io.github.auticad.retailapi.ai;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NumberGuardTest {

    private static final List<Double> DATA = List.of(78659.48, -10.56, 65033.82, -4.2, 57173.85, -3.4);

    private static List<String> check(String text) {
        return NumberGuard.unsupported(text, DATA);
    }

    @Test
    void findsTheInventedNumber() {
        assertEquals(List.of("5,1"),
                check("Monza chiude a 78.659 euro, in calo del 10,6%. Seregno perde il 4,2%, Lissone il 5,1%."));
    }

    @Test
    void correctRoundingsAreAccepted() {
        assertEquals(List.of(), check("78.659,48 | 78659 | 78.659,5 | -10,56 | 10.6 | 11 | 57.174"));
    }

    @Test
    void smallErrorsOnLargeAmountsAreNotAccepted() {
        assertEquals(List.of("78.900"), check("Monza chiude a 78.900 euro."));
        assertEquals(List.of("78.660"), check("circa 78.660 euro"));
        assertEquals(List.of("10,5"), check("calo del 10,5%"));
    }

    @Test
    void aPercentageMustMatchAPercentage() {
        List<Double> amounts = List.of(5.0, 78659.48, -10.56);
        List<Double> percentages = List.of(-10.56);
        assertEquals(List.of(), NumberGuard.unsupported("i 5 negozi, Monza -10,6 %", amounts, percentages));
        assertEquals(List.of("5"), NumberGuard.unsupported("calo del 5%", amounts, percentages));
        assertEquals(List.of("5"), NumberGuard.unsupported("calo del 5 per cento", amounts, percentages));
    }

    @Test
    void codesAreNotNumbers() {
        assertEquals(List.of(), check("Il prodotto GI-06 nel negozio S1, report_2"));
    }

    @Test
    void numbersInReadsTheItalianNotationAndIgnoresTheSign() {
        assertEquals(List.of(78659.48, 10.56, 24.0, 17.0, 0.0),
                NumberGuard.numbersIn("Monza: 78.659,48 € (-10,56%) il 24 dicembre alle 17:00"));
        assertEquals(List.of(), NumberGuard.numbersIn("Nessuna cifra, solo il codice GI-06"));
    }
}
