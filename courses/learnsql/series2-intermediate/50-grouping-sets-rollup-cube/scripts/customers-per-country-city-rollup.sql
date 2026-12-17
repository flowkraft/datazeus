SELECT "Country", "City", COUNT(*) AS "Customers"
FROM "Customers"
GROUP BY ROLLUP ("Country", "City")
ORDER BY 1, 2;
