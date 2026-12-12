package io.github.auticad.retailapi.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Controlla che la chiave OpenAI sia configurata prima di consumare quota: senza chiave la risposta è 503, non un errore criptico. */
@Component
public class AiGuard {

    static final String PLACEHOLDER = "not-configured";

    private final String apiKey;

    public AiGuard(@Value("${spring.ai.openai.api-key:" + PLACEHOLDER + "}") String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.strip();
    }

    public boolean configured() {
        return !apiKey.isEmpty() && !PLACEHOLDER.equals(apiKey);
    }

    public void require() {
        if (!configured()) {
            throw new AiUnavailableException("Funzione AI non attiva: manca OPENAI_API_KEY nel file .env del server.");
        }
    }
}
