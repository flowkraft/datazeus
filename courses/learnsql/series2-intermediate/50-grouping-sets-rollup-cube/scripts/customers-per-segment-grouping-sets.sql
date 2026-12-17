SELECT "Segment", COUNT(*) AS "Customers"
FROM "Customers"
GROUP BY GROUPING SETS (("Segment"), ())
ORDER BY 1;
