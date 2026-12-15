SELECT "CompanyName", "Country", 'Customer' AS "Kind"
FROM "Customers"
UNION ALL
SELECT "CompanyName", "Country"
FROM "Suppliers"
ORDER BY "Country", "CompanyName";
