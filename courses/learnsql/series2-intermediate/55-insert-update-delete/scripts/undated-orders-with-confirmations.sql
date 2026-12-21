SELECT o."OrderID", o."ShippedDate", c."DeliveredDate"
FROM "Orders" o
JOIN "CourierConfirmations" c ON c."OrderID" = o."OrderID"
WHERE o."ShippedDate" IS NULL
ORDER BY o."OrderID", c."ConfirmationID";
