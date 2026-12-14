SELECT "OrderID", "OrderDate",
       COUNT(*) OVER (ORDER BY "OrderDate") AS "Default frame",
       COUNT(*) OVER (ORDER BY "OrderDate", "OrderID"
                      ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS "ROWS frame"
FROM "Orders"
WHERE "OrderDate" >= DATE '2024-12-01' AND "OrderDate" < DATE '2025-01-01'
ORDER BY "OrderDate", "OrderID";
