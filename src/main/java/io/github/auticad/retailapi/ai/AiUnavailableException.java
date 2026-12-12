package io.github.auticad.retailapi.ai;

/** La funzione AI non può rispondere (chiave mancante, servizio non raggiungibile): l'utente riceve 503 e un messaggio chiaro. */
public class AiUnavailableException extends RuntimeException {

    public AiUnavailableException(String message) {
        super(message);
    }

    public AiUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
