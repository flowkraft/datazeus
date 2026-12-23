SELECT c."CategoryName",
       ROUND(AVG(p."UnitPrice"), 2) AS "Average",
       ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY p."UnitPrice")
                  AS NUMERIC), 2) AS "Median"
FROM "Products" p
JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
GROUP BY c."CategoryName"
ORDER BY c."CategoryName";
