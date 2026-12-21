BEGIN;
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (81, 'Alpine Muesli', 12.40), (82, 'Mountain Honey', 16.90)
ON CONFLICT ("ProductID") DO NOTHING;
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (81, 'Alpine Muesli', 12.40), (82, 'Mountain Honey', 16.90)
ON CONFLICT ("ProductID") DO NOTHING;
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (81, 'Alpine Muesli', 12.40), (82, 'Mountain Honey', 16.90)
ON CONFLICT ("ProductID") DO NOTHING;
SELECT COUNT(*) AS "Rows" FROM bramble_products;
ROLLBACK;
