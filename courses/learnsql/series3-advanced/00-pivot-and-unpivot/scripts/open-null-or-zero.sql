SELECT EXTRACT(YEAR FROM "OrderDate") AS "Year",
       SUM(CASE WHEN "Status" = 'Open' THEN 1 END) AS "Open, no ELSE",
       SUM(CASE WHEN "Status" = 'Open' THEN 1 ELSE 0 END) AS "Open, ELSE 0"
FROM "Orders"
GROUP BY EXTRACT(YEAR FROM "OrderDate")
ORDER BY "Year";
