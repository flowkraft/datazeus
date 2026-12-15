WITH confirmed AS (
  SELECT "OrderID" FROM "Orders"
  WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
    AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31'
  INTERSECT
  SELECT "OrderID" FROM "CourierConfirmations"
)
SELECT COUNT(DISTINCT c."OrderID") AS "Orders",
       ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Value"
FROM confirmed c
JOIN "Order Details" d ON d."OrderID" = c."OrderID";
