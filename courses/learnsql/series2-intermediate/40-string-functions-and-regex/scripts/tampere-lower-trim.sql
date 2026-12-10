SELECT "CompanyName", '[' || "City" || ']' AS "City as written"
FROM "Customers"
WHERE lower(trim("City")) = 'tampere'
ORDER BY "CustomerID";
