WITH both_files AS (
  SELECT "OrderID" FROM "CourierConfirmations"
  WHERE "ReceivedDate" = DATE '2024-12-16'
  UNION
  SELECT "OrderID" FROM "CourierConfirmations"
  WHERE "ReceivedDate" = DATE '2024-12-18')
SELECT COUNT(*) AS "Orders" FROM both_files;
