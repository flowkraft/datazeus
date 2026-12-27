SELECT EXTRACT(YEAR FROM "OrderDate") AS "Year",
       "Status",
       COUNT(*) AS "Orders"
FROM "Orders"
GROUP BY EXTRACT(YEAR FROM "OrderDate"), "Status"
ORDER BY "Year", "Status";
