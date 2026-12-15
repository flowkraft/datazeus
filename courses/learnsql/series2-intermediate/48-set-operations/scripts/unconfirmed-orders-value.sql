WITH unconfirmed AS (
  SELECT "OrderID" FROM "Orders"
  WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
    AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31'
  EXCEPT
  SELECT "OrderID" FROM "CourierConfirmations"
)
SELECT COUNT(DISTINCT u."OrderID") AS "Orders",
       ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Value"
FROM unconfirmed u
JOIN "Order Details" d ON d."OrderID" = u."OrderID";
