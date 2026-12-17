SELECT "Segment", COUNT(*) AS "Customers"
FROM "Customers"
GROUP BY "Segment"
UNION ALL
SELECT NULL, COUNT(*)
FROM "Customers"
ORDER BY 1;
