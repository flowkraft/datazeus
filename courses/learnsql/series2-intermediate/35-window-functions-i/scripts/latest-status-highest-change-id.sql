SELECT "Status", COUNT(*) AS "Orders"
FROM "OrderStatusHistory"
WHERE "StatusChangeID" IN (
  SELECT MAX("StatusChangeID")
  FROM "OrderStatusHistory"
  GROUP BY "OrderID")
GROUP BY "Status"
ORDER BY "Orders" DESC;
