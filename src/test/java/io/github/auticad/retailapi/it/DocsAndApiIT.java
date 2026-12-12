package io.github.auticad.retailapi.it;

import io.github.auticad.retailapi.rag.DocIndexer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class DocsAndApiIT extends AbstractIT {

    @Autowired
    DocIndexer indexer;

    @Test
    void indexingIsIdempotentAndWritesTwelveChunks() throws Exception {
        DocIndexer.Outcome first = indexer.index("admin");
        DocIndexer.Outcome second = indexer.index("admin");
        assertThat(first.files()).isEqualTo(8);
        assertThat(first.indexed()).isEqualTo(12);
        assertThat(first.rejected()).isEmpty();
        assertThat(second.indexed()).isEqualTo(12);
        assertThat(indexer.count()).as("rilanciare non duplica").isEqualTo(12);
        assertThat(jdbc.sql("SELECT vector_dims(embedding) FROM doc_chunks LIMIT 1").query(Integer.class).single()).isEqualTo(1536);
    }

    @Test
    void theMenuListsAll29Entries() throws Exception {
        mvc.perform(get("/api/menu").with(user("mario").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(29))
                .andExpect(jsonPath("$.items[*].id", org.hamcrest.Matchers.containsInAnyOrder(java.util.stream.IntStream.rangeClosed(1, 29).boxed().toArray())))
                .andExpect(jsonPath("$.items[*].key", org.hamcrest.Matchers.hasSize(29)))
                .andExpect(jsonPath("$.items[*].group", org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.isIn(
                        java.util.List.of("Analisi", "Prodotti", "Operazioni", "Intelligenza artificiale", "Amministrazione")))))
                .andExpect(jsonPath("$.source").value("DATABASE"));
        String body = mvc.perform(get("/api/menu").with(user("mario").roles("USER"))).andReturn().getResponse().getContentAsString();
        java.util.List<String> keys = com.jayway.jsonpath.JsonPath.read(body, "$.items[*].key");
        assertThat(keys).doesNotHaveDuplicates().allMatch(k -> k.matches("[a-z0-9-]+"));
        java.util.List<String> chats = com.jayway.jsonpath.JsonPath.read(body, "$.items[?(@.kind=='chat')].key");
        assertThat(chats).containsExactlyInAnyOrder("assistente", "agente");
    }

    @Test
    void salesAreImportedFromTheCsvAtStartupAndReportsWork() throws Exception {
        assertThat(jdbc.sql("SELECT count(*) FROM sales").query(Long.class).single()).isEqualTo(54872);
        mvc.perform(get("/api/reports/by-store").param("from", "2026-11-01").param("to", "2026-11-30").with(user("mario").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("table"))
                .andExpect(jsonPath("$.rows.length()").value(5));
    }

    @Test
    void invalidInputGets400NotAStackTrace() throws Exception {
        mvc.perform(get("/api/discount").param("amount", "-1").with(user("mario").roles("USER"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/reports/by-store").param("from", "2026-11-30").param("to", "2026-11-01").with(user("mario").roles("USER")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/products/NOPE/kpi").param("quantity", "1").with(user("mario").roles("USER"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/reports/export").param("kind", "x").param("from", "2026-11-01").param("to", "2026-11-30").with(user("mario").roles("USER")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theCsvExportHasBomSemicolonsAndNeutralizesFormulas() throws Exception {
        byte[] body = mvc.perform(get("/api/reports/export").param("kind", "stores").param("from", "2026-11-01").param("to", "2026-11-30")
                        .with(user("mario").roles("USER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        String text = new String(body, java.nio.charset.StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿negozio;citta;");
        assertThat(io.github.auticad.retailapi.web.ReportControllerAccess.cell("=1+1")).isEqualTo("\"'=1+1\"");
    }

    @Test
    void aNonAdminCannotChangeTheSourceOrImport() throws Exception {
        mvc.perform(post("/api/source").with(user("mario").roles("USER")).with(csrf()).contentType("application/json").content("{\"source\":\"CSV\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/source/import").with(user("mario").roles("USER")).with(csrf()).contentType("application/json").content("{\"replace\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aiReportsWithoutAKeyAnswer503WithAClearMessage() throws Exception {
        // la chiave di prova c'è: qui si simula l'errore del provider, che l'utente vede come 503 e non come 500
        org.mockito.Mockito.when(gateway.structured(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new io.github.auticad.retailapi.ai.AiUnavailableException("Funzione AI non attiva: manca OPENAI_API_KEY nel file .env del server."));
        mvc.perform(post("/api/ai/kpi-comment").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"month\":\"\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("OPENAI_API_KEY")));
    }
}
