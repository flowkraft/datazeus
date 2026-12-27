WITH months AS (
  SELECT DISTINCT "CustomerID",
         CAST(date_trunc('month', "OrderDate") AS DATE) AS "Month"
  FROM "Orders" WHERE "Status" <> 'Cancelled'
), islands AS (
  SELECT *, EXTRACT(YEAR FROM "Month") * 12 + EXTRACT(MONTH FROM "Month")
            - ROW_NUMBER() OVER (PARTITION BY "CustomerID"
                                 ORDER BY "Month") AS "Island"
  FROM months
), runs AS (
  SELECT "CustomerID", MIN("Month") AS "From", COUNT(*) AS "Months",
         MAX(COUNT(*)) OVER (PARTITION BY "CustomerID") AS "Longest"
  FROM islands GROUP BY "CustomerID", "Island"
)
SELECT c."CompanyName" AS "Customer", r."From", r."Months"
FROM runs r JOIN "Customers" c ON c."CustomerID" = r."CustomerID"
WHERE r."Longest" >= 12
ORDER BY "Customer", r."From";
