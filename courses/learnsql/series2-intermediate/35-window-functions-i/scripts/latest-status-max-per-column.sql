SELECT "Status", COUNT(*) AS "Orders"
FROM (SELECT "OrderID", MAX("Status") AS "Status"
      FROM "OrderStatusHistory"
      GROUP BY "OrderID") m
GROUP BY "Status"
ORDER BY "Orders" DESC;
