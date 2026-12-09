WITH numbered AS (
  SELECT ROW_NUMBER() OVER (
           PARTITION BY "OrderID"
           ORDER BY "ReceivedDate", "ConfirmationID"
         ) AS rn
  FROM "CourierConfirmations"
)
SELECT COUNT(*) AS "Rows"
FROM numbered
WHERE rn = 1;
