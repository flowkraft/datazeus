SELECT "WebOrderID", "OrderID"
FROM "WebOrders"
WHERE "Payload" IS NOT JSON
ORDER BY "WebOrderID";
