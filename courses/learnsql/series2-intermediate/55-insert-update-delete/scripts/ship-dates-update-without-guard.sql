BEGIN;
WITH one_per_order AS (
  SELECT "OrderID", "DeliveredDate",
         ROW_NUMBER() OVER (PARTITION BY "OrderID"
                            ORDER BY "ReceivedDate", "ConfirmationID") AS rn
  FROM "CourierConfirmations"
)
UPDATE "Orders" AS o
SET "ShippedDate" = c."DeliveredDate"
FROM one_per_order c
WHERE c."OrderID" = o."OrderID"
  AND c.rn = 1;
SELECT "OrderID", "ShippedDate" FROM "Orders" WHERE "OrderID" = 8012;
ROLLBACK;
