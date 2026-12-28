WITH bought AS (
  SELECT DISTINCT o."CustomerID",
         CAST(date_trunc('month', o."OrderDate") AS DATE) AS "Month"
  FROM "Orders" o JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
  WHERE c."CreatedAt" >= DATE '2020-01-01' AND o."Status" <> 'Cancelled'
), firsts AS (
  SELECT "CustomerID", MIN("Month") AS "Cohort"
  FROM bought GROUP BY "CustomerID"
)
SELECT "Cohort", COUNT(*) AS "Customers"
FROM firsts GROUP BY "Cohort" ORDER BY "Cohort";
