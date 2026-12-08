SELECT pa."ProductName" AS "Product", pb."ProductName" AS "Bought with", COUNT(*) AS "Orders"
FROM "Order Details" a
JOIN "Order Details" b
  ON b."OrderID" = a."OrderID" AND a."ProductID" < b."ProductID"
JOIN "Products" pa ON pa."ProductID" = a."ProductID"
JOIN "Products" pb ON pb."ProductID" = b."ProductID"
GROUP BY pa."ProductName", pb."ProductName"
ORDER BY "Orders" DESC LIMIT 5;
