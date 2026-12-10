SELECT "Country", COUNT(DISTINCT "City") AS "As written",
       COUNT(DISTINCT lower(trim("City"))) AS "Cleaned"
FROM "Customers"
GROUP BY "Country"
HAVING COUNT(DISTINCT "City") > COUNT(DISTINCT lower(trim("City")))
ORDER BY "Country";
