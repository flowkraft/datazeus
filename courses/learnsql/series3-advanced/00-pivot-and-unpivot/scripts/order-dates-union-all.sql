WITH order_dates AS (
  SELECT "OrderID", 'OrderDate' AS "Event", "OrderDate" AS "Date" FROM "Orders"
  UNION ALL
  SELECT "OrderID", 'RequiredDate', "RequiredDate" FROM "Orders"
  UNION ALL
  SELECT "OrderID", 'ShippedDate', "ShippedDate" FROM "Orders"
)
SELECT * FROM order_dates
WHERE "OrderID" = 7619
ORDER BY "Event";
