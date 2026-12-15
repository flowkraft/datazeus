WITH numbered AS (
  SELECT "ConfirmationID", "OrderID", "ReceivedDate",
         ROW_NUMBER() OVER (PARTITION BY "OrderID"
           ORDER BY "ReceivedDate", "ConfirmationID") AS rn
  FROM "CourierConfirmations"
)
SELECT "ConfirmationID", "OrderID", "ReceivedDate"
FROM numbered
WHERE rn > 1
ORDER BY "OrderID", "ConfirmationID";
