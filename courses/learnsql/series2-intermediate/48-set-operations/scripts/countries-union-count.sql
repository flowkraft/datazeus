WITH countries AS (
  SELECT "Country" FROM "Customers"
  UNION
  SELECT "Country" FROM "Suppliers")
SELECT COUNT(*) AS "Rows" FROM countries;
