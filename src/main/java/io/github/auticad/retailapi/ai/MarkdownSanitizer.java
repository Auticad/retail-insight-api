package io.github.auticad.retailapi.ai;

import java.util.regex.Pattern;

/**
 * Toglie dalla risposta del modello ciò che potrebbe portare fuori dall'applicazione: immagini, link, HTML, indirizzi.
 * Il client ripete la pulizia (react-markdown senza HTML e con link disattivati): due difese indipendenti.
 */
public final class MarkdownSanitizer {

    /** Destinazione di un link Markdown, con al massimo un livello di parentesi annidate: javascript:alert(1). */
    private static final String TARGET = "[^()]*(?:\\([^()]*\\)[^()]*)*";
    private static final Pattern IMAGE = Pattern.compile("!\\[([^\\]]*)]\\(" + TARGET + "\\)");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]+)]\\((?:https?:|//|javascript:|data:)" + TARGET + "\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern AUTOLINK = Pattern.compile("<(?:https?:|mailto:)[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern BARE_URL = Pattern.compile("(?i)\\b(?:https?://|www\\.)\\S+");
    private static final Pattern HTML_TAG = Pattern.compile("</?[a-zA-Z][^>]*>");

    private MarkdownSanitizer() {
    }

    public static String clean(String markdown) {
        if (markdown == null) {
            return "";
        }
        String s = IMAGE.matcher(markdown).replaceAll("$1");
        s = LINK.matcher(s).replaceAll("$1");
        s = AUTOLINK.matcher(s).replaceAll("");
        s = BARE_URL.matcher(s).replaceAll("[indirizzo rimosso]");
        s = HTML_TAG.matcher(s).replaceAll("");
        return s.strip();
    }
}
