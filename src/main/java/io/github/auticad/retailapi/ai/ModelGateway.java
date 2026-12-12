package io.github.auticad.retailapi.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.util.List;

/**
 * L'unico punto da cui l'applicazione parla con il modello. Controlla la chiave prima di chiamare e traduce ogni errore
 * del provider in {@link AiUnavailableException}: il messaggio all'utente è chiaro e non contiene mai dettagli della richiesta
 * (né chiavi né testi). Il motivo tecnico finisce solo nel log del server, senza il corpo della richiesta.
 */
@Component
public class ModelGateway {

    private static final Logger log = LoggerFactory.getLogger(ModelGateway.class);

    private final ChatClient client;
    private final ChatMemory memory;
    private final AiGuard guard;

    public ModelGateway(ChatClient.Builder builder, ChatMemory memory, AiGuard guard) {
        this.client = builder.build();
        this.memory = memory;
        this.guard = guard;
    }

    /** Risposta in testo, con eventuali strumenti. */
    public String text(List<Message> messages, Object... tools) {
        guard.require();
        return run("testo" + (tools.length > 0 ? " con " + tools.length + " gruppi di strumenti" : ""), () -> {
            ChatClient.ChatClientRequestSpec spec = client.prompt().messages(messages);
            if (tools.length > 0) {
                spec = spec.tools(tools);
            }
            return spec.call().content();
        });
    }

    /** Come {@link #text}, ma con la memoria della conversazione gestita dall'advisor di Spring AI (voce 19). */
    public String textWithMemory(List<Message> messages, String conversationId, Object... tools) {
        guard.require();
        return run("testo con memoria" + (tools.length > 0 ? " e strumenti" : ""), () -> {
            ChatClient.ChatClientRequestSpec spec = client.prompt().messages(messages)
                    .advisors(MessageChatMemoryAdvisor.builder(memory).build())
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId));
            if (tools.length > 0) {
                spec = spec.tools(tools);
            }
            return spec.call().content();
        });
    }

    /** Risposta strutturata: il modello restituisce JSON che Spring AI converte nel record richiesto. */
    public <T> T structured(List<Message> messages, Class<T> type) {
        guard.require();
        T value = run("risposta strutturata " + type.getSimpleName(), () -> client.prompt().messages(messages).call().entity(type));
        if (value == null) {
            throw new AiUnavailableException("Il modello non ha restituito una risposta nel formato atteso. Riprova.");
        }
        return value;
    }

    /**
     * Per le chiamate al provider che non passano dal ChatClient (per esempio la ricerca per somiglianza, che calcola un embedding):
     * stessi controlli e stessa traduzione degli errori delle altre chiamate.
     */
    public <T> T call(String step, java.util.function.Supplier<T> call) {
        guard.require();
        return run(step, call);
    }

    private <T> T run(String step, java.util.function.Supplier<T> call) {
        try {
            T out = call.get();
            if (out instanceof String s && s.isBlank()) {
                throw new AiUnavailableException("Il modello ha restituito una risposta vuota. Riprova.");
            }
            return out;
        } catch (AiUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // il motivo (classe e messaggio del provider, senza il corpo della richiesta) serve a capire che cosa non va;
            // eventuali frammenti di chiave vengono oscurati
            log.warn("chiamata al modello non riuscita [{}]: {} - {}", step, e.getClass().getSimpleName(), reason(e));
            log.debug("dettaglio", e);
            String hint = e instanceof RestClientException ? "servizio non raggiungibile o limite del provider raggiunto" : "errore del provider";
            throw new AiUnavailableException("Il servizio AI non ha risposto (" + hint + "). Riprova tra poco.", e);
        }
    }

    private static String reason(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String text = (root == e ? "" : root.getClass().getSimpleName() + ": ") + String.valueOf(root.getMessage());
        text = text.replaceAll("sk-[A-Za-z0-9_*.-]+", "sk-***").replaceAll("\\s+", " ");
        return text.length() > 400 ? text.substring(0, 400) + "..." : text;
    }
}
