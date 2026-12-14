WITH customers AS (
  SELECT "CustomerID", COUNT(*) AS "Orders"
  FROM "Orders"
  GROUP BY "CustomerID"
)
SELECT ROW_NUMBER() OVER (ORDER BY "Orders" DESC, "CustomerID") AS "Place",
       "CustomerID", "Orders",
       SUM("Orders") OVER (ORDER BY "Orders" DESC, "CustomerID"
         ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS "So far"
FROM customers
ORDER BY "Place";
