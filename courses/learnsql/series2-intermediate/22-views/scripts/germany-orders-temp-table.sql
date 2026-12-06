CREATE TEMP TABLE germany_orders AS
WITH line_totals AS (
  SELECT "OrderID",
         SUM("UnitPrice" * "Quantity"
           * (1 - "Discount")) AS "Sales"
  FROM "Order Details"
  GROUP BY "OrderID"
)
SELECT o."OrderID", o."Freight", t."Sales"
FROM "Orders" o
JOIN line_totals t ON t."OrderID" = o."OrderID"
WHERE o."ShipCountry" = 'Germany';
