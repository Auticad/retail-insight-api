-- Scopo: fatturato di ogni negozio in ogni mese, ordinato per negozio e mese.
-- Parametri: nessuno
-- Colonne: store_id, city, month (primo giorno del mese), revenue (quantità x prezzo effettivo)
-- Richiede lo schema v2 (vista v_sales_enriched, db/migrations/V2__categories.sql).
-- Con il dataset del progetto restituisce 15 righe: 5 negozi x 3 mesi (settembre-novembre 2026).
SELECT store_id,
       city,
       date_trunc('month', sale_date)::date AS month,
       SUM(revenue)                         AS revenue
FROM v_sales_enriched
GROUP BY store_id, city, month
ORDER BY store_id, month;
