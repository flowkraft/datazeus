WITH bought AS (
  SELECT DISTINCT o."CustomerID",
         CAST(date_trunc('month', o."OrderDate") AS DATE) AS "Month",
         EXTRACT(YEAR FROM o."OrderDate") * 12
       + EXTRACT(MONTH FROM o."OrderDate") AS n
  FROM "Orders" o JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
  WHERE c."CreatedAt" >= DATE '2020-01-01' AND o."Status" <> 'Cancelled'
), months AS (
  SELECT MIN("Month") OVER (PARTITION BY "CustomerID") AS "Cohort",
         n - MIN(n) OVER (PARTITION BY "CustomerID") AS m
  FROM bought
)
SELECT "Cohort", m AS "Month", COUNT(*) AS "Customers",
       ROUND(100.0 * COUNT(*) / FIRST_VALUE(COUNT(*))
             OVER (PARTITION BY "Cohort" ORDER BY m)) AS "Retention %"
FROM months
GROUP BY "Cohort", m
ORDER BY "Cohort", m;
