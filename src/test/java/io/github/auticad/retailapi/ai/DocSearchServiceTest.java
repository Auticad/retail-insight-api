package io.github.auticad.retailapi.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DocSearchServiceTest {

    @Test
    void excerptCollapsesWhitespaceAndCutsLongPassages() {
        assertThat(DocSearchService.excerpt("riga uno\n\n  riga   due")).isEqualTo("riga uno riga due");
        String cut = DocSearchService.excerpt("parola ".repeat(200));
        assertThat(cut).hasSizeLessThanOrEqualTo(DocSearchService.MAX_EXCERPT).endsWith("…");
        assertThat(DocSearchService.excerpt(null)).isEmpty();
    }
}
