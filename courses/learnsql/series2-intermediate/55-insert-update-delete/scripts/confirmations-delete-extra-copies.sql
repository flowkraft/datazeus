BEGIN;
WITH numbered AS (
  SELECT "ConfirmationID",
         ROW_NUMBER() OVER (PARTITION BY "OrderID"
                            ORDER BY "ReceivedDate", "ConfirmationID") AS rn
  FROM "CourierConfirmations"
)
DELETE FROM "CourierConfirmations"
WHERE "ConfirmationID" IN (SELECT "ConfirmationID" FROM numbered WHERE rn > 1);
SELECT COUNT(*) AS "Rows", COUNT(DISTINCT "OrderID") AS "Orders" FROM "CourierConfirmations";
ROLLBACK;
