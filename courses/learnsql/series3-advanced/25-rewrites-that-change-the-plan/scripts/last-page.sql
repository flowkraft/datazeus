EXPLAIN ANALYZE
SELECT "OrderID", "OrderDate", "CustomerID", "ShipCountry"
FROM "Orders"
ORDER BY "OrderDate" DESC, "OrderID" DESC
LIMIT 20 OFFSET 999980;
