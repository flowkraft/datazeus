SELECT cu."Country",
       CASE WHEN GROUPING(cu."Region") = 1 THEN 'All regions'
            ELSE COALESCE(cu."Region", '(no region)') END AS "Region",
       ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Sales"
FROM "Orders" o
JOIN "Order Details" d ON d."OrderID" = o."OrderID"
JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
  AND cu."Country" IN ('Canada', 'Germany')
GROUP BY ROLLUP (cu."Country", cu."Region")
ORDER BY GROUPING(cu."Country"), cu."Country", GROUPING(cu."Region"), cu."Region";
