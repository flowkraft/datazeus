WITH order_values AS (
  SELECT "OrderID",
         SUM("UnitPrice" * "Quantity" * (1 - "Discount")) AS "Value"
  FROM "Order Details"
  GROUP BY "OrderID"
)
SELECT ROUND(AVG("Value"), 2) AS "Average",
       ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "Value")
                  AS NUMERIC), 2) AS "Median"
FROM order_values
WHERE "Value" < (SELECT MAX("Value") FROM order_values);
