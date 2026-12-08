SELECT a."ProductID", b."ProductID" AS "Bought with"
FROM "Order Details" a
JOIN "Order Details" b ON b."OrderID" = a."OrderID"
WHERE a."OrderID" = 9760
ORDER BY a."ProductID", b."ProductID";
