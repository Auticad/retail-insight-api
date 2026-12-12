package io.github.auticad.retailapi.ai;

import io.github.auticad.retailapi.board.NoticeBoard;
import io.github.auticad.retailapi.data.SalesStore;
import io.github.auticad.retailapi.domain.model.Store;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Briefing del giorno. I fatti (fatturato, confronti, prodotti da riordinare) li calcola il codice ({@link BriefingFacts});
 * il modello li racconta in poche righe e ogni cifra che scrive viene verificata dal {@link NumberGuard}, con una sola riscrittura.
 * I titoli degli avvisi sono testo scritto da persone: entrano nel prompt come dato, con i delimitatori neutralizzati.
 */
@Service
public class BriefingService {

    public record Briefing(BriefingFacts facts, String markdown, List<String> warnings) {
    }

    private final ModelGateway gateway;
    private final UsageLimiter limiter;
    private final SalesStore store;
    private final NoticeBoard board;

    public BriefingService(ModelGateway gateway, UsageLimiter limiter, SalesStore store, NoticeBoard board) {
        this.gateway = gateway;
        this.limiter = limiter;
        this.store = store;
        this.board = board;
    }

    public Briefing briefing(String username) {
        SalesStore.Snapshot snap = store.current();
        Map<String, String> names = new HashMap<>();
        for (Store s : store.stores().findAll()) {
            names.put(s.getId(), s.getCity());
        }
        List<String> titles = board.active(store.today(), 3).stream().map(NoticeBoard.Notice::title).toList();
        BriefingFacts facts = BriefingFacts.of(snap.sales(), store.products().findAll(), names, titles)
                .orElseThrow(() -> new IllegalStateException("nessuna vendita caricata: importa il CSV con «Importa il CSV nel database» o cambia sorgente con «Sorgente dei dati»"));
        return limiter.job(username, UsageLimiter.AI_JOB, () -> {
            List<Message> messages = new ArrayList<>(List.of(new SystemMessage(Prompts.load("daily-briefing")),
                    new UserMessage("<briefing>\n" + facts.table() + "</briefing>")));
            String text = gateway.text(messages);
            List<String> bad = NumberGuard.unsupported(text, facts.numbers(), facts.percentages());
            if (!bad.isEmpty()) {
                messages.add(new AssistantMessage(text));
                messages.add(new UserMessage("Correzione: i numeri " + String.join(", ", bad)
                        + " non sono nei dati. Riscrivi usando solo i numeri dei dati."));
                text = gateway.text(messages);
                bad = NumberGuard.unsupported(text, facts.numbers(), facts.percentages());
            }
            return new Briefing(facts, MarkdownSanitizer.clean(text),
                    bad.isEmpty() ? List.of() : List.of("Numeri non presenti nei dati (verifica a mano): " + String.join(", ", bad)));
        });
    }
}
