package io.github.auticad.retailapi.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownSanitizerTest {

    @Test
    void imagesAreRemovedKeepingTheAltText() {
        assertThat(MarkdownSanitizer.clean("Guarda ![grafico](https://evil.example/x.png?d=segreto) ora")).isEqualTo("Guarda grafico ora");
    }

    @Test
    void externalLinksBecomePlainText() {
        assertThat(MarkdownSanitizer.clean("Vai su [il sito](https://evil.example/p) subito")).isEqualTo("Vai su il sito subito");
        assertThat(MarkdownSanitizer.clean("[clic](javascript:alert(1))")).isEqualTo("clic");
    }

    @Test
    void bareUrlsAndAutolinksAreRemoved() {
        assertThat(MarkdownSanitizer.clean("Scrivi a <https://evil.example> o www.evil.example/a")).doesNotContain("evil");
    }

    @Test
    void htmlTagsAreStripped() {
        assertThat(MarkdownSanitizer.clean("<script>alert(1)</script>Ciao <b>mondo</b>")).doesNotContain("<").contains("Ciao mondo");
    }

    @Test
    void tablesAndCitationsSurvive() {
        String md = "| A | B |\n|---|---|\n| 1 | 2 |\n\nVedi [policy-resi.md]";
        assertThat(MarkdownSanitizer.clean(md)).isEqualTo(md);
    }

    @Test
    void nullBecomesEmpty() {
        assertThat(MarkdownSanitizer.clean(null)).isEmpty();
    }
}
