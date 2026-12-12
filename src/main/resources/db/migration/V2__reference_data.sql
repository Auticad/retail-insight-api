-- Anagrafiche di riferimento: negozi, categorie, prodotti di abbigliamento (gli stessi di data/sales.csv).
INSERT INTO stores (store_id, name, city, sqm) VALUES
    ('S1', 'Monza Centro', 'Monza',   180),
    ('S2', 'Lissone',      'Lissone',  95),
    ('S3', 'Desio',        'Desio',   130),
    ('S4', 'Seregno',      'Seregno', 150),
    ('S5', 'Arcore',       'Arcore',   80);

INSERT INTO categories (name) VALUES
    ('accessori'), ('basic'), ('camiceria'), ('capispalla'), ('denim'), ('maglieria'), ('pantaloni');

INSERT INTO products (sku, name, category_id, list_price, unit_cost)
SELECT v.sku, v.name, c.category_id, v.list_price, v.unit_cost
FROM (VALUES
    ('FE-01', 'Felpa in cotone',   'maglieria',   39.90, 16.00),
    ('JE-02', 'Jeans slim',        'denim',       59.00, 27.50),
    ('TS-03', 'T-shirt basic',     'basic',       14.90,  5.20),
    ('MA-05', 'Maglione merino',   'maglieria',   79.00, 38.00),
    ('GI-06', 'Giacca imbottita',  'capispalla', 129.00, 61.00),
    ('SC-07', 'Sciarpa in lana',   'accessori',   24.90,  9.80),
    ('CA-08', 'Camicia oxford',    'camiceria',   34.90, 14.50),
    ('PO-09', 'Polo piquet',       'basic',       29.90, 11.90),
    ('CR-10', 'Cintura in pelle',  'accessori',   19.90,  7.10),
    ('PA-11', 'Pantalone chino',   'pantaloni',   49.90, 21.00),
    ('CI-12', 'Cuffia in lana',    'accessori',   22.90,  8.40),
    ('BO-13', 'Bomber leggero',    'capispalla',  69.00, 30.50)
) AS v(sku, name, category, list_price, unit_cost)
JOIN categories c ON c.name = v.category;
