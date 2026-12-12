package io.github.auticad.retailapi.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NoticeDraftServiceTest {

    @Test
    void markdownLinksAndHtmlAreRemovedAndTheTextIsOneLine() {
        String out = NoticeDraftService.plain("**Chiusura** <b>anticipata</b>\n\n- vedi [qui](https://esempio.it/x) o https://esempio.it", 400);
        assertThat(out).doesNotContain("**", "<b>", "https", "](", "\n").contains("Chiusura").contains("anticipata");
    }

    @Test
    void longTextIsCutAtTheLimitWithAnEllipsis() {
        String out = NoticeDraftService.plain("a".repeat(500), 120);
        assertThat(out).hasSize(120).endsWith("…");
    }

    @Test
    void nullBecomesEmpty() {
        assertThat(NoticeDraftService.plain(null, 120)).isEmpty();
    }
}
