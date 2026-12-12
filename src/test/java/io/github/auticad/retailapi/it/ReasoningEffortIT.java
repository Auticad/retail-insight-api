package io.github.auticad.retailapi.it;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * I modelli GPT-5.4 e successivi in Chat Completions accettano le funzioni (@Tool) solo con reasoning_effort = none;
 * con il predefinito del modello (medium) le voci 19 e 21 rispondono 503. Il server simulato (tools/mock-openai) rifiuta
 * con 400 le richieste con funzioni senza «none»: questo test impedisce di perdere l'impostazione per distrazione.
 */
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class ReasoningEffortIT extends AbstractIT {

    @Autowired
    Environment env;

    @Test
    void chatCallsWithToolsAreSentWithReasoningEffortNone() {
        assertThat(env.getProperty("spring.ai.openai.chat.reasoning-effort")).isEqualTo("none");
    }
}
