WITH numbered AS (
  SELECT "OrderID", "Status",
         ROW_NUMBER() OVER (PARTITION BY "OrderID"
                            ORDER BY "ChangedAt" DESC) AS rn
  FROM "OrderStatusHistory"
)
SELECT "Status", COUNT(*) AS "Orders"
FROM numbered
WHERE rn = 1
GROUP BY "Status";
