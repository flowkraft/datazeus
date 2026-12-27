SELECT (CAST("Payload" AS JSON)
          -> 'ship_to' -> 'country') = 'Finland' AS "Finland?"
FROM "WebOrders"
WHERE "WebOrderID" = 1;
