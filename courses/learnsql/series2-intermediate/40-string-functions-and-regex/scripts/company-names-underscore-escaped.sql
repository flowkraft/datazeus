SELECT COUNT(*) AS "Names"
FROM "Customers"
WHERE "CompanyName" LIKE '%\_%' ESCAPE '\';
