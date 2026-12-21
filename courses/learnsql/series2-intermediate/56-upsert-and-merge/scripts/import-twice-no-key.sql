BEGIN;
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (81, 'Alpine Muesli', 12.40), (82, 'Mountain Honey', 16.90);
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (81, 'Alpine Muesli', 12.40), (82, 'Mountain Honey', 16.90);
SELECT COUNT(*) AS "Rows", COUNT(DISTINCT "ProductID") AS "Products" FROM bramble_products;
ROLLBACK;
