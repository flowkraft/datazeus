WITH delivered_not_lost AS (
  SELECT "OrderID" FROM "CourierConfirmations"
  EXCEPT
  SELECT "OrderID" FROM "Orders"
  WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
    AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31'
)
SELECT d."OrderID", o."OrderDate", o."ShippedDate"
FROM delivered_not_lost d
JOIN "Orders" o ON o."OrderID" = d."OrderID"
ORDER BY d."OrderID";
