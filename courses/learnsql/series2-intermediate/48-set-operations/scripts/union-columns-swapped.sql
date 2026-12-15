SELECT "CompanyName", "Country", 'Customer' AS "Kind"
FROM "Customers"
UNION ALL
SELECT "Country", "CompanyName", 'Supplier'
FROM "Suppliers"
ORDER BY "Kind" DESC, "CompanyName";
