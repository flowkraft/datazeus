SELECT COUNT(*) AS "Customers"
FROM "Customers"
WHERE "CustomerID" IN (
  SELECT "CustomerID" FROM "Orders"
  WHERE "OrderDate" >= DATE '2024-12-01'
    AND "OrderDate" <  DATE '2025-01-01');
