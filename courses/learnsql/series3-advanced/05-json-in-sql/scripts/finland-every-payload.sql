SELECT COUNT(*) AS "Orders"
FROM "WebOrders"
WHERE CAST("Payload" AS JSON) -> 'ship_to' ->> 'country' = 'Finland';
