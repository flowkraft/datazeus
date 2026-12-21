BEGIN;
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (13, 'Nordic Couscous', 19.10), (21, 'Classic Oat Flakes', 10.45),
       (34, 'Highland Syrup', 49.93), (41, 'Nordic Ale', 10.08),
       (47, 'Spiced Dried Apricots', 28.11), (68, 'Smoked Feta', 55.16),
       (74, 'Heritage Pesto', 28.01), (81, 'Alpine Muesli', 12.40),
       (82, 'Mountain Honey', 16.90)
ON CONFLICT ("ProductID") DO UPDATE
SET "ProductName" = EXCLUDED."ProductName",
    "UnitPrice" = EXCLUDED."UnitPrice";
SELECT * FROM bramble_products ORDER BY "ProductID";
ROLLBACK;
