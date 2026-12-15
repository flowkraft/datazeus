SELECT "ConfirmationID", "OrderID", "ReceivedDate"
FROM "CourierConfirmations"
WHERE "ConfirmationID" NOT IN (
  SELECT MIN("ConfirmationID")
  FROM "CourierConfirmations"
  GROUP BY "OrderID")
ORDER BY "OrderID", "ConfirmationID";
