WITH austria AS (
  SELECT o."OrderID", o."OrderDate"
  FROM "Orders" o JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
  WHERE c."Country" = 'Austria'
), monthly AS (
  SELECT s.month AS "Month", COUNT(a."OrderID") AS "Orders"
  FROM generate_series(TIMESTAMP '2024-01-01', TIMESTAMP '2024-12-01',
                       INTERVAL '1 month') AS s(month)
  LEFT JOIN austria a ON date_trunc('month', a."OrderDate") = s.month
  GROUP BY s.month
)
SELECT "Month", "Orders",
       LAG("Month") OVER (ORDER BY "Month") AS "Month before",
       LAG("Orders") OVER (ORDER BY "Month") AS "Orders before"
FROM monthly
ORDER BY "Month";
