SELECT "OrderID", "ReceivedDate",
       ROW_NUMBER() OVER (PARTITION BY "OrderID"
         ORDER BY "ReceivedDate", "ConfirmationID") AS rn
FROM "CourierConfirmations"
ORDER BY "OrderID", rn;
