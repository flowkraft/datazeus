SELECT "Channel",
       EXTRACT(YEAR FROM "OrderDate") AS "Year",
       COUNT(*) AS "Orders"
FROM "Orders"
GROUP BY "Channel", EXTRACT(YEAR FROM "OrderDate")
ORDER BY "Channel", "Year";
