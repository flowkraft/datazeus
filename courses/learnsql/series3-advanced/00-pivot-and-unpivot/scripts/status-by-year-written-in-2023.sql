SELECT EXTRACT(YEAR FROM "OrderDate") AS "Year",
       SUM(CASE WHEN "Status" = 'Shipped' THEN 1 ELSE 0 END) AS "Shipped",
       SUM(CASE WHEN "Status" = 'Cancelled' THEN 1 ELSE 0 END) AS "Cancelled",
       COUNT(*) AS "All orders"
FROM "Orders"
GROUP BY EXTRACT(YEAR FROM "OrderDate")
ORDER BY "Year";
