WITH months AS (
  SELECT CAST(date_trunc('month', "OrderDate") AS DATE) AS "Month",
         COUNT(*) AS "Orders"
  FROM "Orders"
  WHERE "CustomerID" = 'BRAM2' AND "Status" <> 'Cancelled'
  GROUP BY "Month"
), marked AS (
  SELECT "Month", "Orders" > 0 AS "Ordered",
         CASE WHEN ("Orders" > 0)
                 = (LAG("Orders") OVER (ORDER BY "Month") > 0)
              THEN 0 ELSE 1 END AS "Changes"
  FROM months
), numbered AS (
  SELECT *, SUM("Changes") OVER (ORDER BY "Month") AS "Run"
  FROM marked
)
SELECT "Run", "Ordered", MIN("Month") AS "From", MAX("Month") AS "To",
       COUNT(*) AS "Months"
FROM numbered GROUP BY "Run", "Ordered" ORDER BY "Run";
