package io.github.auticad.retailapi.it;

import io.github.auticad.retailapi.ai.AiUnavailableException;
import io.github.auticad.retailapi.ai.ChatService;
import io.github.auticad.retailapi.ai.DocTools;
import io.github.auticad.retailapi.ai.QuotaExceededException;
import io.github.auticad.retailapi.ai.Route;
import io.github.auticad.retailapi.ai.RouteDecision;
import io.github.auticad.retailapi.ai.SalesTools;
import io.github.auticad.retailapi.rag.DocIndexer;
import io.github.auticad.retailapi.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * Il chatbot con database, strumenti, permessi e quota veri; il modello è simulato da uno script scritto nel test.
 * Si verifica ciò che l'applicazione garantisce indipendentemente dal modello: rotte, strumenti, controllo dei numeri,
 * citazioni, quota, isolamento delle conversazioni.
 */
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class ChatServiceIT extends AbstractIT {

    private static boolean indexed;

    @Autowired
    ChatService chat;
    @Autowired
    DocIndexer indexer;

    @BeforeEach
    void setUp() throws Exception {
        reset(gateway);
        routerByKeywords();
        if (!indexed) {
            indexer.index("admin");
            indexed = true;
        }
    }

    // --- helpers ---------------------------------------------------------------------------------------------------

    private void routerByKeywords() {
        when(gateway.structured(anyList(), eq(RouteDecision.class))).thenAnswer(inv -> {
            String q = lastUserText(inv.getArgument(0)).toLowerCase();
            Route r = q.contains("tempo") || q.contains("poesia") ? Route.OUT_OF_SCOPE
                    : q.contains("fatturato") && q.contains("regola") ? Route.BOTH
                    : q.contains("fatturato") ? Route.DATA
                    : q.contains("rendere") || q.contains("regola") ? Route.POLICY : Route.OUT_OF_SCOPE;
            return new RouteDecision(r);
        });
    }

    private static String lastUserText(List<Message> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i) instanceof UserMessage u) {
                return u.getText();
            }
        }
        return "";
    }

    private static <T> T tool(InvocationOnMock inv, Class<T> type) {
        for (Object o : (Object[]) inv.getRawArguments()[1]) {
            if (type.isInstance(o)) {
                return type.cast(o);
            }
        }
        throw new AssertionError("strumento non passato al modello: " + type.getSimpleName());
    }

    private void script(java.util.function.Function<InvocationOnMock, String> behavior) {
        doAnswer(inv -> behavior.apply(inv)).when(gateway).text(anyList(), any(Object[].class));
    }

    // --- rotte -----------------------------------------------------------------------------------------------------

    @Test
    void outOfScopeIsRefusedWithoutCallingAnyOtherModelOrTool() {
        AtomicInteger textCalls = new AtomicInteger();
        script(inv -> { textCalls.incrementAndGet(); return "non dovrebbe succedere"; });
        ChatService.Reply r = chat.ask("mario", ChatService.Mode.ASSISTANT, null, "Che tempo fa domani a Monza?");
        assertThat(r.route()).isEqualTo(Route.OUT_OF_SCOPE);
        assertThat(r.answer()).contains("fuori ambito");
        assertThat(textCalls).hasValue(0);
    }

    @Test
    void aDataQuestionReadsTheDatabaseThroughTheReadOnlyTool() {
        script(inv -> "Ecco i dati:\n\n" + tool(inv, SalesTools.class).month_over_month("2026-11"));
        ChatService.Reply r = chat.ask("mario", ChatService.Mode.ASSISTANT, null, "Quanto ha fatturato ogni negozio a novembre?");
        assertThat(r.route()).isEqualTo(Route.DATA);
        assertThat(r.answer()).contains("S1").contains("€");
        assertThat(r.warnings()).isEmpty();
    }

    @Test
    void anInventedNumberTriggersOneRewriteAndTheCorrectedAnswerIsAccepted() {
        AtomicInteger calls = new AtomicInteger();
        script(inv -> {
            String real = tool(inv, SalesTools.class).month_over_month("2026-11");
            return calls.incrementAndGet() == 1 ? "Il fatturato totale è 999.999,99 €." : "Dati:\n\n" + real;
        });
        ChatService.Reply r = chat.ask("mario", ChatService.Mode.ASSISTANT, null, "Quanto ha fatturato la catena a novembre?");
        assertThat(calls).hasValue(2);
        assertThat(r.answer()).doesNotContain("999.999,99");
        assertThat(r.warnings()).isEmpty();
    }

    @Test
    void ifTheNumberIsStillWrongAfterTheRewriteTheAnswerIsKeptButFlagged() {
        script(inv -> {
            tool(inv, SalesTools.class).month_over_month("2026-11");
            return "Il fatturato totale è 999.999,99 €.";
        });
        ChatService.Reply r = chat.ask("mario", ChatService.Mode.ASSISTANT, null, "Quanto ha fatturato la catena a novembre?");
        assertThat(r.warnings()).anyMatch(w -> w.contains("999.999,99"));
    }

    @Test
    void aDataAnswerWithoutAnyToolCallIsDiscarded() {
        script(inv -> "Il fatturato è di circa cinque milioni.");
        ChatService.Reply r = chat.ask("mario", ChatService.Mode.ASSISTANT, null, "Quanto ha fatturato la catena a novembre?");
        assertThat(r.answer()).doesNotContain("cinque milioni").contains("Riformula");
        assertThat(r.warnings()).isNotEmpty();
    }

    @Test
    void policyAnswersKeepOnlyCitationsOfDocumentsActuallyRead() {
        script(inv -> {
            tool(inv, DocTools.class).search_company_docs("rendere i capi a prezzo pieno con scontrino e cartellino");
            return "Si può rendere entro 30 giorni [policy-resi.md]. Vedi anche [documento-inventato.md].";
        });
        ChatService.Reply r = chat.ask("mario", ChatService.Mode.ASSISTANT, null, "Entro quanto posso rendere un capo?");
        assertThat(r.route()).isEqualTo(Route.POLICY);
        assertThat(r.sources()).contains("policy-resi.md");
        assertThat(r.answer()).contains("[policy-resi.md]").doesNotContain("documento-inventato");
        assertThat(r.warnings()).anyMatch(w -> w.contains("documento-inventato.md"));
    }

    @Test
    void documentSearchBelowTheThresholdReturnsNothingInsteadOfRandomText() {
        AtomicReference<String> result = new AtomicReference<>();
        script(inv -> {
            result.set(tool(inv, DocTools.class).search_company_docs("astronave marziana quantistica"));
            return "Non trovo questa regola nei documenti aziendali.";
        });
        chat.ask("mario", ChatService.Mode.ASSISTANT, null, "Qual è la regola sugli astronavi?");
        assertThat(result.get()).contains("Nessun documento pertinente");
    }

    // --- conversazioni, memoria, validazione -----------------------------------------------------------------------

    @Test
    void theSecondTurnSeesTheFirstAndTheRouterGetsThePreviousQuestion() {
        List<List<Message>> seen = new java.util.ArrayList<>();
        script(inv -> {
            seen.add(inv.getArgument(0));
            return "Dati:\n\n" + tool(inv, SalesTools.class).month_over_month("2026-11");
        });
        ChatService.Reply first = chat.ask("mario", ChatService.Mode.ASSISTANT, null, "Quanto ha fatturato ogni negozio a novembre?");
        List<List<Message>> routerCalls = new java.util.ArrayList<>();
        when(gateway.structured(anyList(), eq(RouteDecision.class))).thenAnswer(inv -> {
            routerCalls.add(inv.getArgument(0));
            return new RouteDecision(Route.DATA);
        });
        chat.ask("mario", ChatService.Mode.ASSISTANT, first.conversationId(), "E quanto ha fatturato a ottobre?");
        assertThat(seen.get(1).stream().map(Message::getText)).anyMatch(t -> t.contains("ogni negozio a novembre"));
        assertThat(lastUserText(routerCalls.getFirst())).contains("<domanda_precedente>");
    }

    @Test
    void aConversationBelongsToItsOwnerAndOthersGetNotFound() {
        ChatService.Reply r = chat.ask("mario", ChatService.Mode.ASSISTANT, null, "Che tempo fa?");
        assertThatThrownBy(() -> chat.ask("admin", ChatService.Mode.ASSISTANT, r.conversationId(), "Quanto ha fatturato Monza?"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> chat.ask("mario", ChatService.Mode.AGENT, r.conversationId(), "Che tempo fa?"))
                .as("una conversazione dell'assistente non si riapre come agente")
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> chat.ask("mario", ChatService.Mode.ASSISTANT, "non-un-uuid", "Che tempo fa?"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void emptyAndOverlongQuestionsAreRejected() {
        assertThatThrownBy(() -> chat.ask("mario", ChatService.Mode.ASSISTANT, null, "   ")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> chat.ask("mario", ChatService.Mode.ASSISTANT, null, "a".repeat(501))).isInstanceOf(ApiException.class);
    }

    // --- quota -----------------------------------------------------------------------------------------------------

    @Test
    void theTwentyFirstQuestionOfTheDayIsRefused() {
        ensureUser("quota_user", "Quota-test-pw-1234");
        for (int i = 1; i <= 20; i++) {
            ChatService.Reply r = chat.ask("quota_user", ChatService.Mode.ASSISTANT, null, "Che tempo fa?");
            assertThat(r.remaining()).isEqualTo(20 - i);
        }
        assertThatThrownBy(() -> chat.ask("quota_user", ChatService.Mode.ASSISTANT, null, "Che tempo fa?"))
                .isInstanceOf(QuotaExceededException.class);
        assertThat(chat.remaining("quota_user")).isZero();
        assertThat(chat.remaining("mario")).as("la quota è per utente").isPositive();
    }

    @Test
    void aProviderFailureDoesNotCostAQuestion() {
        ensureUser("refund_user", "Refund-test-pw-1234");
        when(gateway.structured(anyList(), eq(RouteDecision.class))).thenThrow(new AiUnavailableException("servizio non raggiungibile"));
        assertThatThrownBy(() -> chat.ask("refund_user", ChatService.Mode.ASSISTANT, null, "Quanto ha fatturato Monza?"))
                .isInstanceOf(AiUnavailableException.class);
        assertThat(chat.remaining("refund_user")).isEqualTo(20);
    }
}
