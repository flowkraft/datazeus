SELECT COUNT(*) AS "Pairs"
FROM "Order Details" a
JOIN "Order Details" b
  ON b."OrderID" = a."OrderID"
 AND a."ProductID" < b."ProductID";
