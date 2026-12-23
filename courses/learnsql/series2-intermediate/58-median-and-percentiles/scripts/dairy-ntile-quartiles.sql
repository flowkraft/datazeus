SELECT "ProductName", "UnitPrice",
       NTILE(4) OVER (ORDER BY "UnitPrice", "ProductID") AS "Quartile"
FROM "Products"
WHERE "CategoryID" = 4
ORDER BY "UnitPrice", "ProductID";
