SELECT COUNT(*) AS "Brackets",
       SUM(CASE WHEN "Phone" LIKE '(__) %' THEN 1 ELSE 0 END) AS "Two digits"
FROM "Customers"
WHERE "Phone" LIKE '(%';
