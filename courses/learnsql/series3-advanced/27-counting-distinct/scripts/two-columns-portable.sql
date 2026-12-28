SELECT COUNT(*) AS "Pairs"
FROM (
  SELECT DISTINCT "CustomerID", "EmployeeID"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2023-01-01'
    AND "OrderDate" < DATE '2024-01-01'
    AND "Status" <> 'Cancelled'
) AS "P";
