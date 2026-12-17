SELECT "Country", "CompanyName", "Region"
FROM "Customers"
WHERE "Country" IN ('Canada', 'Germany')
ORDER BY 1, 2;
