package io.github.auticad.retailapi.ai;

import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Prima barriera del chatbot: una chiamata al modello, senza strumenti, che decide la rotta.
 * Se la rotta è OUT_OF_SCOPE non si chiama nessun altro modello né si apre alcuno strumento.
 */
@Component
public class QuestionRouter {

    private final ModelGateway gateway;
    private final String system = Prompts.load("router");

    public QuestionRouter(ModelGateway gateway) {
        this.gateway = gateway;
    }

    public Route route(String question, String previousQuestion) {
        StringBuilder user = new StringBuilder();
        if (previousQuestion != null && !previousQuestion.isBlank()) {
            user.append("<domanda_precedente>").append(neutralize(previousQuestion)).append("</domanda_precedente>\n");
        }
        user.append("<domanda>").append(neutralize(question)).append("</domanda>");
        List<Message> messages = List.of(new SystemMessage(system), new UserMessage(user.toString()));
        RouteDecision decision = gateway.structured(messages, RouteDecision.class);
        return decision.route() == null ? Route.OUT_OF_SCOPE : decision.route();
    }

    /** L'utente non può chiudere il delimitatore e uscire dal dato. */
    static String neutralize(String text) {
        return text.replace("<", "‹").replace(">", "›");
    }
}
