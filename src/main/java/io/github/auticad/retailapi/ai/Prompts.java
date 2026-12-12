package io.github.auticad.retailapi.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Carica i prompt da src/main/resources/prompts e sostituisce i segnaposto {nome} a mano (niente template engine: i testi dell'utente non vi passano mai). */
public final class Prompts {

    private Prompts() {
    }

    public static String load(String name, Map<String, String> values) {
        String text;
        try (InputStream in = Prompts.class.getResourceAsStream("/prompts/" + name + ".txt")) {
            if (in == null) {
                throw new IllegalStateException("prompt non trovato: " + name);
            }
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (Map.Entry<String, String> e : values.entrySet()) {
            text = text.replace("{" + e.getKey() + "}", e.getValue());
        }
        return text;
    }

    public static String load(String name) {
        return load(name, Map.of());
    }
}
