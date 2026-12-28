EXPLAIN ANALYZE
SELECT "OrderID", "OrderDate", "CustomerID", "ShipCountry"
FROM "Orders"
WHERE EXTRACT(YEAR FROM "OrderDate") = 2023
  AND "Status" <> 'Cancelled'
ORDER BY "OrderDate" DESC, "OrderID" DESC
LIMIT 20 OFFSET 100000;
