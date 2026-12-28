SELECT "OrderID", "OrderDate", "CustomerID", "ShipCountry"
FROM "Orders"
WHERE "OrderDate" < TIMESTAMP '2024-12-31'
ORDER BY "OrderDate" DESC
LIMIT 20;
