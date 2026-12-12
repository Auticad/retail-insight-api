-- Scopo: fatturato, margine e margine percentuale di ogni categoria in un periodo,
--        dal margine percentuale più alto al più basso.
-- Parametri: 2
--   1 = data iniziale (inclusa)
--   2 = data finale (inclusa)
-- Colonne: category, revenue, margin, margin_pct (due decimali), skus (prodotti distinti venduti)
-- Su tutto il periodo: accessori 62,0 | basic 61,4 | camiceria 57,8 | pantaloni 57,4 | maglieria 53,8 | capispalla 53,0 | denim 52,8
-- I capispalla hanno più ricavi (299.665,52) ma uno dei margini percentuali più bassi.
SELECT category,
       SUM(revenue)                                      AS revenue,
       SUM(margin)                                       AS margin,
       ROUND(100 * SUM(margin) / SUM(revenue), 2)        AS margin_pct,
       COUNT(DISTINCT sku)                               AS skus
FROM v_sales_enriched
WHERE sale_date BETWEEN ? AND ?
GROUP BY category
ORDER BY margin_pct DESC, category;
