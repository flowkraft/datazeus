WITH order_values AS (
  SELECT "OrderID",
         SUM("UnitPrice" * "Quantity" * (1 - "Discount")) AS "Value"
  FROM "Order Details"
  GROUP BY "OrderID"
), numbered AS (
  SELECT "OrderID", ROUND("Value", 2) AS "Order value",
         ROW_NUMBER() OVER (ORDER BY "Value", "OrderID") AS rn
  FROM order_values
)
SELECT rn, "OrderID", "Order value"
FROM numbered
WHERE rn IN (5000, 5001);
