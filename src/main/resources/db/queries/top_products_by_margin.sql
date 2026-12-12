-- Scopo: i prodotti che generano più margine in un periodo.
-- Parametri: 3
--   1 = data iniziale (inclusa)
--   2 = data finale (inclusa)
--   3 = numero massimo di prodotti da restituire
-- Colonne: sku, name, margin (quantità x (prezzo praticato - costo))
-- A parità di margine decide lo SKU, così l'ordine è sempre lo stesso (lo stesso criterio di SalesAnalytics).
-- sale_date è un DATE: con le date BETWEEN include entrambi gli estremi senza insidie;
-- con i timestamp servirebbero >= e < del giorno successivo.
-- Novembre 2026: GI-06 32191,19 | MA-05 20159,04 | BO-13 19187,26 | JE-02 15918,93 | PA-11 13705,32
SELECT sku,
       product      AS name,
       SUM(margin)  AS margin
FROM v_sales_enriched
WHERE sale_date BETWEEN ? AND ?
GROUP BY sku, product
ORDER BY margin DESC, sku
LIMIT ?;
