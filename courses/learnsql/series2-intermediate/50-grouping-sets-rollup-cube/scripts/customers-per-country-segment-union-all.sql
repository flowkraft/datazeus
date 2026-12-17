SELECT "Country", "Segment", COUNT(*) AS "Customers"
FROM "Customers" GROUP BY "Country", "Segment"
UNION ALL
SELECT "Country", NULL, COUNT(*)
FROM "Customers" GROUP BY "Country"
UNION ALL
SELECT NULL, "Segment", COUNT(*)
FROM "Customers" GROUP BY "Segment"
UNION ALL
SELECT NULL, NULL, COUNT(*) FROM "Customers"
ORDER BY 1, 2;
