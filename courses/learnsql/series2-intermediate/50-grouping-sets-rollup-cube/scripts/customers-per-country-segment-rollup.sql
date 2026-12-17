SELECT "Country", "Segment", COUNT(*) AS "Customers"
FROM "Customers"
GROUP BY ROLLUP ("Country", "Segment")
ORDER BY 1, 2;
