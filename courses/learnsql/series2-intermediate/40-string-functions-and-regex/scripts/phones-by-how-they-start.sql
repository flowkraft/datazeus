SELECT CASE WHEN "Phone" LIKE '+%' THEN 'starts with +'
            WHEN "Phone" LIKE '(%' THEN 'starts with ('
            WHEN "Phone" LIKE '00%' THEN 'starts with 00'
            ELSE 'digits and spaces' END AS "Written",
       COUNT(*) AS "Phones"
FROM "Customers"
GROUP BY 1
ORDER BY "Phones" DESC;
