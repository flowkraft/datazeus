EXPLAIN
SELECT "ShipCountry", COUNT(*) AS orders
FROM "Orders"
GROUP BY "ShipCountry"
HAVING "ShipCountry" = 'Italy';
EXPLAIN
SELECT "ShipCountry", COUNT(*) AS orders
FROM "Orders"
WHERE "ShipCountry" = 'Italy'
GROUP BY "ShipCountry";
