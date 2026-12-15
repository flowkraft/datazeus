SELECT o."OrderID", o."OrderDate", o."CustomerID"
FROM "Orders" o
WHERE o."Status" = 'Shipped' AND o."ShippedDate" IS NULL
  AND o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31'
  AND NOT EXISTS (SELECT 1 FROM "CourierConfirmations" c
                  WHERE c."OrderID" = o."OrderID")
ORDER BY o."OrderID";
