ALTER TABLE bramble_products ADD PRIMARY KEY ("ProductID");
BEGIN;
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (81, 'Alpine Muesli', 12.40), (82, 'Mountain Honey', 16.90);
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
VALUES (81, 'Alpine Muesli', 12.40), (82, 'Mountain Honey', 16.90);
ROLLBACK;
