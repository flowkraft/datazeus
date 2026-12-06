CREATE OR REPLACE VIEW customer_totals AS
SELECT o."CustomerID",
       SUM(d."UnitPrice" * d."Quantity"
         * (1 - d."Discount")) AS "Total",
       COUNT(DISTINCT o."OrderID") AS "Orders"
FROM "Orders" o
JOIN "Order Details" d
  ON d."OrderID" = o."OrderID"
GROUP BY o."CustomerID";
