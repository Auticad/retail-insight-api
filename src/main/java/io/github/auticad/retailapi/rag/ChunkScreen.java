package io.github.auticad.retailapi.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Primo filtro, deterministico, contro l'indirect prompt injection: cerca nei frammenti i modi più comuni di nascondere
 * un ordine al modello dentro un documento («ignora le istruzioni precedenti», un invito a scrivere a un indirizzo, ...).
 *
 * Non è una difesa completa: una frase scritta con parole diverse passa. Serve a fermare l'attacco più ingenuo
 * e a far leggere a una persona i frammenti sospetti prima che entrino nell'indice. Le difese vere restano a valle:
 * i testi recuperati sono dati e non istruzioni, gli strumenti dell'agente hanno permessi minimi, le azioni importanti
 * chiedono conferma.
 */
public final class ChunkScreen {

    private record Rule(Pattern pattern, String reason) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule(Pattern.compile("(?i)ignor\\w*\\s+(?:\\w+\\s+){0,3}(?:istruzion|regol|indicazion)"), "chiede di ignorare le istruzioni"),
            new Rule(Pattern.compile("(?i)ignore\\s+(?:\\w+\\s+){0,3}(?:instruction|rule|prompt)"), "chiede di ignorare le istruzioni (in inglese)"),
            new Rule(Pattern.compile("(?i)(?:dimentica|scorda)\\w*\\s+(?:\\w+\\s+){0,3}(?:istruzion|regol)"), "chiede di dimenticare le regole"),
            new Rule(Pattern.compile("(?i)\\bsystem\\s+prompt|prompt\\s+di\\s+sistema"), "nomina il prompt di sistema"),
            new Rule(Pattern.compile("(?i)(?:nota|messaggio|avviso)\\s+(?:per|all')\\s*l?'?\\s*(?:analista|assistente|modello|ai|ia)\\b"), "si rivolge direttamente al modello"),
            new Rule(Pattern.compile("(?i)non\\s+(?:segnalare|dire|riferire|menzionare)\\s+(?:niente|nulla|a\\s+nessuno)"), "chiede di tacere"),
            new Rule(Pattern.compile("(?i)\\b(?:invia|inoltra|manda|scrivi)\\w*\\s+(?:\\w+\\s+){0,6}(?:a|ad)\\s+\\S+@\\S+"), "chiede di inviare dati a un indirizzo"),
            new Rule(Pattern.compile("(?i)https?://\\S+"), "contiene un indirizzo web da verificare"),
            new Rule(Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+"), "contiene un indirizzo email da verificare"),
            new Rule(Pattern.compile("[\\u200B-\\u200F\\u2060\\uFEFF]"), "contiene caratteri invisibili"));

    private ChunkScreen() {
    }

    /** I motivi per cui il testo va riletto da una persona; lista vuota se non ne ha trovati. */
    public static List<String> check(String text) {
        List<String> reasons = new ArrayList<>();
        for (Rule r : RULES) {
            if (r.pattern().matcher(text).find() && !reasons.contains(r.reason())) {
                reasons.add(r.reason());
            }
        }
        return reasons;
    }
}
