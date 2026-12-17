SELECT "Country", "Segment", COUNT(*) AS "Customers"
FROM "Customers"
GROUP BY CUBE ("Country", "Segment")
ORDER BY 1, 2;
