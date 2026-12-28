SELECT "Months active", COUNT(*) AS "Customers"
FROM (
  SELECT "CustomerID",
         COUNT(DISTINCT EXTRACT(MONTH FROM "OrderDate")) AS "Months active"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2023-01-01'
    AND "OrderDate" < DATE '2023-04-01'
    AND "Status" <> 'Cancelled'
  GROUP BY "CustomerID"
) AS "PerCustomer"
GROUP BY "Months active"
ORDER BY "Months active";
