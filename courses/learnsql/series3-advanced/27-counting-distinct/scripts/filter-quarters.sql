SELECT COUNT(DISTINCT "CustomerID")
         FILTER (WHERE EXTRACT(QUARTER FROM "OrderDate") = 1) AS "Q1",
       COUNT(DISTINCT "CustomerID")
         FILTER (WHERE EXTRACT(QUARTER FROM "OrderDate") = 2) AS "Q2",
       COUNT(DISTINCT "CustomerID")
         FILTER (WHERE EXTRACT(QUARTER FROM "OrderDate") = 3) AS "Q3",
       COUNT(DISTINCT "CustomerID")
         FILTER (WHERE EXTRACT(QUARTER FROM "OrderDate") = 4) AS "Q4",
       COUNT(DISTINCT "CustomerID") AS "The year"
FROM "Orders"
WHERE "OrderDate" >= DATE '2023-01-01'
  AND "OrderDate" < DATE '2024-01-01'
  AND "Status" <> 'Cancelled';
