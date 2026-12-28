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
SELECT "Cohort", COUNT(*) FILTER (WHERE m = 0) AS "Size",
       COUNT(*) FILTER (WHERE m = 1) AS "M1",
       COUNT(*) FILTER (WHERE m = 2) AS "M2",
       COUNT(*) FILTER (WHERE m = 3) AS "M3",
       COUNT(*) FILTER (WHERE m = 6) AS "M6",
       COUNT(*) FILTER (WHERE m = 12) AS "M12"
FROM months GROUP BY "Cohort" ORDER BY "Cohort";
