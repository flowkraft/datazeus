WITH months AS (
  SELECT "CustomerID",
         CAST(date_trunc('month', "OrderDate") AS DATE) AS "Month"
  FROM "Orders" WHERE "Status" <> 'Cancelled'
), islands AS (
  SELECT *, EXTRACT(YEAR FROM "Month") * 12 + EXTRACT(MONTH FROM "Month")
            - ROW_NUMBER() OVER (PARTITION BY "CustomerID"
                                 ORDER BY "Month") AS "Island"
  FROM months
)
SELECT COUNT(DISTINCT "Island") AS "Runs", COUNT(*) AS "Rows"
FROM islands
WHERE "CustomerID" = 'DUNEP';
