BEGIN;
INSERT INTO bramble_products ("ProductID", "ProductName", "UnitPrice")
SELECT pc."ProductID", p."ProductName", pc."NewPrice"
FROM "PriceChanges" pc
JOIN "Products" p ON p."ProductID" = pc."ProductID"
WHERE p."SupplierID" = 3
ON CONFLICT ("ProductID") DO UPDATE
SET "UnitPrice" = EXCLUDED."UnitPrice";
SELECT b."ProductID", b."UnitPrice" AS "Now", p."UnitPrice" AS "Catalogue"
FROM bramble_products b JOIN "Products" p ON p."ProductID" = b."ProductID"
ORDER BY b."ProductID";
ROLLBACK;
