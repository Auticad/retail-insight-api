package io.github.auticad.retailapi.config;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * Due viste sulla stessa tabella {@code doc_chunks}: una per scrivere (indicizzazione, utente proprietario)
 * e una per cercare (utente agent_ro, solo SELECT). Il chatbot riceve solo la seconda.
 */
@Configuration
public class AiConfig {

    public static final String READ_ONLY_STORE = "readOnlyVectorStore";
    private static final int DIMENSIONS = 1536;           // text-embedding-3-small, come in V4__doc_chunks.sql

    @Bean
    @Primary
    public VectorStore docVectorStore(DataSource dataSource, EmbeddingModel embeddingModel) {
        return build(new JdbcTemplate(dataSource), embeddingModel);
    }

    @Bean(name = READ_ONLY_STORE)
    public VectorStore readOnlyVectorStore(@Qualifier("readOnlyDataSource") DataSource readOnly, EmbeddingModel embeddingModel) {
        return build(new JdbcTemplate(readOnly), embeddingModel);
    }

    private static VectorStore build(JdbcTemplate jdbc, EmbeddingModel embeddingModel) {
        return PgVectorStore.builder(jdbc, embeddingModel)
                .vectorTableName("doc_chunks")
                .dimensions(DIMENSIONS)
                .distanceType(PgVectorStore.PgDistanceType.COSINE_DISTANCE)
                .indexType(PgVectorStore.PgIndexType.HNSW)
                .initializeSchema(false)
                .build();
    }
}
