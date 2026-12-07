SELECT o."OrderID", o."ShipCountry"
FROM "Orders" o
WHERE EXISTS (SELECT 1 FROM "Order Details" od
  WHERE od."OrderID" = o."OrderID"
  HAVING SUM(od."Quantity") > 400)
ORDER BY o."OrderID";
