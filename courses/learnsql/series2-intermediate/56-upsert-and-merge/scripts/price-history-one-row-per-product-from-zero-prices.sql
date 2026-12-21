BEGIN;
UPDATE bramble_products SET "UnitPrice" = 0;
WITH latest AS (
  SELECT pc."ProductID", pc."NewPrice",
         ROW_NUMBER() OVER (PARTITION BY pc."ProductID"
                            ORDER BY pc."ChangedDate" DESC) AS rn
  FROM "PriceChanges" pc JOIN "Products" p ON p."ProductID" = pc."ProductID"
  WHERE p."SupplierID" = 3
)
INSERT INTO bramble_products ("ProductID", "UnitPrice")
SELECT "ProductID", "NewPrice" FROM latest WHERE rn = 1
ON CONFLICT ("ProductID") DO UPDATE
SET "UnitPrice" = EXCLUDED."UnitPrice";
SELECT b."ProductID", b."UnitPrice" AS "Now", p."UnitPrice" AS "Catalogue"
FROM bramble_products b JOIN "Products" p ON p."ProductID" = b."ProductID"
ORDER BY b."ProductID";
ROLLBACK;
