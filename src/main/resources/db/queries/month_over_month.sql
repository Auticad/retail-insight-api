-- Scopo: fatturato mensile di ogni negozio, variazione rispetto al mese precedente e posizione nel mese.
-- Parametri: nessuno
-- Colonne: store_id, month, revenue,
--          change_pct (variazione % sul mese precedente dello stesso negozio; NULL nel primo mese, che non ha un precedente),
--          rank_in_month (1 = negozio che fattura di più in quel mese)
-- LAG guarda la riga precedente nella partizione del negozio; RANK numera i negozi dentro ogni mese.
-- Novembre 2026: Monza (S1) resta prima ma perde il 10,56% rispetto a ottobre.
WITH monthly AS (
    SELECT store_id,
           date_trunc('month', sale_date)::date AS month,
           SUM(revenue)                         AS revenue
    FROM v_sales_enriched
    GROUP BY store_id, month
)
SELECT store_id,
       month,
       revenue,
       ROUND(100 * (revenue / LAG(revenue) OVER w - 1), 2)       AS change_pct,
       RANK() OVER (PARTITION BY month ORDER BY revenue DESC)    AS rank_in_month
FROM monthly
WINDOW w AS (PARTITION BY store_id ORDER BY month)
ORDER BY month, rank_in_month, store_id;
