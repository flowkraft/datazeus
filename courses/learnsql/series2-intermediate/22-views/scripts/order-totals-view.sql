CREATE VIEW order_totals AS
WITH line_totals AS (
  SELECT "OrderID",
         SUM("UnitPrice" * "Quantity"
           * (1 - "Discount")) AS "Sales"
  FROM "Order Details"
  GROUP BY "OrderID"
)
SELECT o."OrderID", o."CustomerID",
       o."ShipCountry", o."Freight", t."Sales"
FROM "Orders" o
JOIN line_totals t ON t."OrderID" = o."OrderID";
