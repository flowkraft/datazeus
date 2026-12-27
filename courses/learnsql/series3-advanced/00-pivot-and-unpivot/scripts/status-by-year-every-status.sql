SELECT EXTRACT(YEAR FROM "OrderDate") AS "Year",
       SUM(CASE WHEN "Status" = 'Cancelled'
           THEN 1 ELSE 0 END) AS "Cancelled",
       SUM(CASE WHEN "Status" = 'Open'
           THEN 1 ELSE 0 END) AS "Open",
       SUM(CASE WHEN "Status" = 'Shipped'
           THEN 1 ELSE 0 END) AS "Shipped"
FROM "Orders"
GROUP BY EXTRACT(YEAR FROM "OrderDate")
ORDER BY "Year";
