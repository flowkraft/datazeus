SELECT "StatusChangeID", "OrderID", "Status", "ChangedAt"
FROM "OrderStatusHistory"
WHERE "OrderID" = 101
ORDER BY "StatusChangeID";
