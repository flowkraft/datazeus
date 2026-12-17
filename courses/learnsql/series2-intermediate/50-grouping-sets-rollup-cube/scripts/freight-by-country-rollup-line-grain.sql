SELECT cu."Country",
       ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Sales",
       ROUND(SUM(o."Freight"), 2) AS "Freight"
FROM "Orders" o
JOIN "Order Details" d ON d."OrderID" = o."OrderID"
JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
GROUP BY ROLLUP (cu."Country")
ORDER BY GROUPING(cu."Country") DESC, 3 DESC;
