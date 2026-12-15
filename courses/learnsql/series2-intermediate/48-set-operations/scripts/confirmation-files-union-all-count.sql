WITH both_files AS (
  SELECT "OrderID" FROM "CourierConfirmations"
  WHERE "ReceivedDate" = DATE '2024-12-16'
  UNION ALL
  SELECT "OrderID" FROM "CourierConfirmations"
  WHERE "ReceivedDate" = DATE '2024-12-18')
SELECT COUNT(*) AS "Rows" FROM both_files;
