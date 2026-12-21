BEGIN;
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (13, 'Nordic Couscous', 19.10), (21, 'Classic Oat Flakes', 10.45),
       (34, 'Highland Syrup', 49.93), (41, 'Nordic Ale', 10.08),
       (47, 'Spiced Dried Apricots', 28.11), (68, 'Smoked Feta', 55.16),
       (74, 'Heritage Pesto', 28.01), (81, 'Alpine Muesli', 12.40),
       (82, 'Mountain Honey', 16.90)
ON CONFLICT ("ProductID") DO UPDATE
SET "UnitPrice" = EXCLUDED."UnitPrice"
WHERE bramble_products."UnitPrice" <> EXCLUDED."UnitPrice";
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (13, 'Nordic Couscous', 19.10), (21, 'Classic Oat Flakes', 10.45),
       (34, 'Highland Syrup', 49.93), (41, 'Nordic Ale', 10.08),
       (47, 'Spiced Dried Apricots', 28.11), (68, 'Smoked Feta', 55.16),
       (74, 'Heritage Pesto', 28.01), (81, 'Alpine Muesli', 12.40),
       (82, 'Mountain Honey', 16.90)
ON CONFLICT ("ProductID") DO UPDATE
SET "UnitPrice" = EXCLUDED."UnitPrice"
WHERE bramble_products."UnitPrice" <> EXCLUDED."UnitPrice";
SELECT COUNT(*) AS "Rows" FROM bramble_products;
ROLLBACK;
