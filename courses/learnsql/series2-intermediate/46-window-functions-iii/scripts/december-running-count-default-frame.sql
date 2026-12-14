SELECT "OrderID", "OrderDate",
       COUNT(*) OVER (ORDER BY "OrderDate") AS "Running count"
FROM "Orders"
WHERE "OrderDate" >= DATE '2024-12-01' AND "OrderDate" < DATE '2025-01-01'
ORDER BY "OrderDate", "OrderID";
