package io.github.auticad.retailapi.ai;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Trova nel testo i numeri che non corrispondono a nessun valore dei dati forniti.
 *
 * Un numero è accettato se è un arrotondamento corretto di un valore dei dati alla precisione con cui è scritto:
 * per 78.659,48 vanno bene «78.659», «78.659,5» e «78.659,48», non «78.900». Una tolleranza percentuale
 * lascerebbe invece passare errori di centinaia di euro sui fatturati.
 *
 * Il controllo non coglie gli errori di significato: un numero giusto attribuito al negozio sbagliato,
 * o un calo descritto come crescita (il segno è ignorato perché in prosa si scrive «in calo del 10,6%»).
 * Resta quindi necessaria la lettura di una persona.
 */
public final class NumberGuard {

    // 78.659 | 78659 | -10,6 | 10.6 | 1.234,56 ; le cifre attaccate a lettere o trattini (GI-06, S1) sono codici
    private static final Pattern NUMBER = Pattern.compile(
            "(?<![\\w-])(?:-?\\d{1,3}(?:\\.\\d{3})+(?:,\\d+)?|-?\\d+(?:[.,]\\d+)?)");
    private static final Pattern THOUSANDS = Pattern.compile("-?\\d{1,3}(?:\\.\\d{3})+(?:,\\d+)?");
    private static final Pattern PERCENT = Pattern.compile("\\s*(?:%|per\\s?cento)");
    private static final double EPSILON = 1e-7;

    private NumberGuard() {
    }

    public static List<String> unsupported(String text, Collection<Double> allowed) {
        return unsupported(text, allowed, allowed);
    }

    /**
     * Come sopra, ma un numero seguito da «%» o «per cento» deve corrispondere a una percentuale dei dati:
     * altrimenti il numero dei negozi (5) basterebbe a far passare un inventato «calo del 5%».
     */
    public static List<String> unsupported(String text, Collection<Double> allowed, Collection<Double> percentages) {
        List<String> bad = new ArrayList<>();
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            String raw = m.group();
            String plain = normalize(raw);
            double value = Math.abs(Double.parseDouble(plain));
            int dot = plain.indexOf('.');
            int decimals = dot < 0 ? 0 : plain.length() - dot - 1;
            double halfUnit = 0.5 * Math.pow(10, -decimals);
            Collection<Double> candidates = PERCENT.matcher(text).region(m.end(), text.length()).lookingAt()
                    ? percentages : allowed;
            boolean found = candidates.stream().anyMatch(a -> Math.abs(Math.abs(a) - value) <= halfUnit + EPSILON);
            if (!found) {
                bad.add(raw);
            }
        }
        return bad;
    }

    /** Tutti i numeri scritti nel testo (in valore assoluto), con la stessa lettura italiana usata dal controllo. */
    public static List<Double> numbersIn(String text) {
        List<Double> out = new ArrayList<>();
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            out.add(Math.abs(Double.parseDouble(normalize(m.group()))));
        }
        return out;
    }

    /** Dalla scrittura italiana a quella di Java: «1.234,56» diventa «1234.56». */
    private static String normalize(String s) {
        if (THOUSANDS.matcher(s).matches()) {
            return s.replace(".", "").replace(',', '.');
        }
        return s.replace(',', '.');
    }
}
