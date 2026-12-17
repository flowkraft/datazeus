SELECT "Country", "Region", 0 AS "IsTotal",
       COUNT(*) AS "Customers"
FROM "Customers" WHERE "Country" = 'Germany'
GROUP BY "Country", "Region"
UNION ALL
SELECT "Country", NULL, 1, COUNT(*)
FROM "Customers" WHERE "Country" = 'Germany'
GROUP BY "Country"
ORDER BY 3;
