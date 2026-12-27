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
  SELECT "CustomerID", COUNT(*) AS "Months", MAX("Month") AS "To"
  FROM islands GROUP BY "CustomerID", "Island"
)
SELECT c."CompanyName" AS "Customer",
       MAX(r."Months") AS "Longest run", MAX(r."To") AS "Last month"
FROM runs r JOIN "Customers" c ON c."CustomerID" = r."CustomerID"
GROUP BY c."CompanyName"
HAVING MAX(r."Months") >= 12
ORDER BY "Last month", "Longest run" DESC, "Customer";
