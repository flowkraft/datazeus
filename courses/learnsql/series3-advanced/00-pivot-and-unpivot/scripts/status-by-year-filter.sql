SELECT EXTRACT(YEAR FROM "OrderDate") AS "Year",
       COUNT(*) FILTER (WHERE "Status" = 'Cancelled')
           AS "Cancelled",
       COUNT(*) FILTER (WHERE "Status" = 'Open')
           AS "Open",
       COUNT(*) FILTER (WHERE "Status" = 'Shipped')
           AS "Shipped"
FROM "Orders"
GROUP BY EXTRACT(YEAR FROM "OrderDate")
ORDER BY "Year";
