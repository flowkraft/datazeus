BEGIN;
MERGE INTO bramble_products AS t
USING (VALUES (13, 'Nordic Couscous', 19.10), (21, 'Classic Oat Flakes', 10.45),
              (34, 'Highland Syrup', 49.93), (41, 'Nordic Ale', 10.08),
              (47, 'Spiced Dried Apricots', 28.11), (68, 'Smoked Feta', 55.16),
              (74, 'Heritage Pesto', 28.01), (81, 'Alpine Muesli', 12.40),
              (82, 'Mountain Honey', 16.90)) AS s ("ProductID", "ProductName", "UnitPrice")
ON t."ProductID" = s."ProductID"
WHEN MATCHED THEN UPDATE SET "ProductName" = s."ProductName", "UnitPrice" = s."UnitPrice"
WHEN NOT MATCHED THEN INSERT ("ProductID", "ProductName", "UnitPrice")
  VALUES (s."ProductID", s."ProductName", s."UnitPrice");
SELECT COUNT(*) AS "Rows" FROM bramble_products;
ROLLBACK;
DROP TABLE bramble_products;
