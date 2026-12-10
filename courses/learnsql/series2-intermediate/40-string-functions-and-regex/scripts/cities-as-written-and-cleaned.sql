SELECT COUNT(DISTINCT "City") AS "As written",
       COUNT(DISTINCT lower(trim("City"))) AS "Cleaned"
FROM "Customers";
