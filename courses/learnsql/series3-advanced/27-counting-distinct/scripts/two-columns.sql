SELECT COUNT(DISTINCT ("CustomerID", "EmployeeID")) AS "Pairs"
FROM "Orders"
WHERE "OrderDate" >= DATE '2023-01-01'
  AND "OrderDate" < DATE '2024-01-01'
  AND "Status" <> 'Cancelled';
