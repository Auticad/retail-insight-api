package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.board.NoticeBoard;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Bozza di un avviso per la bacheca. Non pubblica nulla: l'amministratore rilegge e pubblica da sé. L'argomento è testo libero
 * dell'utente: entra nel prompt come dato (delimitatori neutralizzati) e ogni numero della bozza deve comparire nell'argomento.
 */
@Service
public class NoticeDraftService {

    public static final int MIN_TOPIC = 5;
    public static final int MAX_TOPIC = 300;

    public record Draft(String title, String body, List<String> warnings) {
    }

    private final ModelGateway gateway;
    private final UsageLimiter limiter;

    public NoticeDraftService(ModelGateway gateway, UsageLimiter limiter) {
        this.gateway = gateway;
        this.limiter = limiter;
    }

    public Draft draft(String username, String topic) {
        String t = topic == null ? "" : topic.strip();
        if (t.length() < MIN_TOPIC || t.length() > MAX_TOPIC) {
            throw new IllegalArgumentException("descrivi l'argomento dell'avviso in " + MIN_TOPIC + "-" + MAX_TOPIC + " caratteri");
        }
        List<Double> allowed = NumberGuard.numbersIn(t);
        return limiter.job(username, UsageLimiter.AI_JOB, () -> {
            List<Message> messages = new ArrayList<>(List.of(new SystemMessage(Prompts.load("notice-draft")),
                    new UserMessage("<argomento>" + QuestionRouter.neutralize(t) + "</argomento>")));
            NoticeDraft d = gateway.structured(messages, NoticeDraft.class);
            List<String> problems = check(d, allowed);
            if (!problems.isEmpty()) {
                messages.add(new AssistantMessage((d.title() == null ? "" : d.title()) + "\n" + (d.body() == null ? "" : d.body())));
                messages.add(new UserMessage("Correzione: " + String.join(" ", problems) + " Riscrivi rispettando le regole."));
                d = gateway.structured(messages, NoticeDraft.class);
                problems = check(d, allowed);
            }
            String title = plain(d.title(), NoticeBoard.MAX_TITLE);
            String body = plain(d.body(), NoticeBoard.MAX_BODY);
            List<String> warnings = new ArrayList<>(problems.isEmpty() ? List.of() : List.of("Da verificare a mano: " + String.join(" ", problems)));
            if (title.isBlank() || body.isBlank()) {
                throw new AiUnavailableException("Il modello non ha prodotto una bozza utilizzabile. Riprova.");
            }
            return new Draft(title, body, warnings);
        });
    }

    private static List<String> check(NoticeDraft d, List<Double> allowed) {
        List<String> problems = new ArrayList<>();
        if (d == null || d.title() == null || d.title().isBlank() || d.body() == null || d.body().isBlank()) {
            problems.add("Titolo e testo non possono essere vuoti.");
            return problems;
        }
        if (d.title().length() > NoticeBoard.MAX_TITLE || d.body().length() > NoticeBoard.MAX_BODY) {
            problems.add("Il titolo deve stare in " + NoticeBoard.MAX_TITLE + " caratteri e il testo in " + NoticeBoard.MAX_BODY + ".");
        }
        List<String> bad = NumberGuard.unsupported(d.title() + "\n" + d.body(), allowed);
        if (!bad.isEmpty()) {
            problems.add("I numeri " + String.join(", ", bad) + " non sono nell'argomento: togli o correggi.");
        }
        return problems;
    }

    /** Testo semplice su una riga: niente Markdown, link o HTML, e nei limiti della bacheca. */
    static String plain(String text, int max) {
        String s = MarkdownSanitizer.clean(text).replaceAll("[*_`#>~|]+", "").replaceAll("\\s+", " ").strip();
        return s.length() <= max ? s : s.substring(0, max - 1).strip() + "…";
    }
}
