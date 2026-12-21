WITH one_per_order AS (
  SELECT "OrderID", "DeliveredDate",
         ROW_NUMBER() OVER (PARTITION BY "OrderID"
                            ORDER BY "ReceivedDate", "ConfirmationID") AS rn
  FROM "CourierConfirmations"
)
SELECT o."OrderID", o."ShippedDate", c."DeliveredDate"
FROM "Orders" o
JOIN one_per_order c ON c."OrderID" = o."OrderID"
WHERE c.rn = 1
  AND o."ShippedDate" IS NULL
ORDER BY o."OrderID";
