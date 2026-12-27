SELECT "Status", COUNT(*) AS "Orders"
FROM "Orders"
GROUP BY "Status"
ORDER BY "Status";
