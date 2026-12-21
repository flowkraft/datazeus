CREATE TABLE bramble_products AS
SELECT "ProductID", "ProductName", "UnitPrice"
FROM "Products"
WHERE "SupplierID" = 3;
SELECT * FROM bramble_products ORDER BY "ProductID";
