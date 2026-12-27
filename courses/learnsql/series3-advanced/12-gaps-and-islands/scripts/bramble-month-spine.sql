WITH months AS (
  SELECT CAST(m.month AS DATE) AS "Month", COUNT(o."OrderID") AS "Orders"
  FROM generate_series(TIMESTAMP '2020-01-01', TIMESTAMP '2024-12-01',
                       INTERVAL '1 month') AS m(month)
  LEFT JOIN "Orders" o ON date_trunc('month', o."OrderDate") = m.month
   AND o."CustomerID" = 'BRAM2' AND o."Status" <> 'Cancelled'
  GROUP BY m.month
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
