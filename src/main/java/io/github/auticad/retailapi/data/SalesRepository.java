package io.github.auticad.retailapi.data;

import io.github.auticad.retailapi.domain.model.Sale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.util.List;

/** Le vendite nella tabella {@code sales}: lettura completa, conteggio, importazione in un'unica transazione. */
@Repository
public class SalesRepository {

    private static final int BATCH = 1_000;

    private final JdbcClient jdbc;
    private final JdbcTemplate template;

    public SalesRepository(JdbcClient jdbc, JdbcTemplate template) {
        this.jdbc = jdbc;
        this.template = template;
    }

    public long count() {
        return jdbc.sql("SELECT count(*) FROM sales").query(Long.class).single();
    }

    public List<Sale> findAll() {
        return jdbc.sql("SELECT store_id, sku, sale_date, quantity, unit_price FROM sales ORDER BY sale_id")
                .query((rs, n) -> new Sale(rs.getString("store_id"), rs.getString("sku"),
                        rs.getObject("sale_date", java.time.LocalDate.class), rs.getInt("quantity"), rs.getBigDecimal("unit_price")))
                .list();
    }

    /**
     * Scrive le vendite in batch. Con {@code replace} svuota prima la tabella (TRUNCATE è transazionale in PostgreSQL:
     * se un inserimento fallisce, anche lo svuotamento viene annullato). Il parametro è l'unico modo in cui un valore entra nell'SQL.
     */
    @Transactional
    public int insertAll(List<Sale> sales, boolean replace) {
        if (replace) {
            template.execute("TRUNCATE sales RESTART IDENTITY");
        }
        String sql = "INSERT INTO sales (store_id, sku, sale_date, quantity, unit_price) VALUES (?, ?, ?, ?, ?)";
        int written = 0;
        for (int from = 0; from < sales.size(); from += BATCH) {
            List<Sale> chunk = sales.subList(from, Math.min(from + BATCH, sales.size()));
            template.batchUpdate(sql, chunk, chunk.size(), (ps, s) -> {
                ps.setString(1, s.storeId());
                ps.setString(2, s.sku());
                ps.setDate(3, Date.valueOf(s.date()));
                ps.setInt(4, s.quantity());
                ps.setBigDecimal(5, s.unitPrice());
            });
            written += chunk.size();
        }
        return written;
    }
}
