SELECT CAST("Payload" AS JSON)
         -> 'ship_to' ->> 'country'
         AS "Country"
FROM "WebOrders"
WHERE "WebOrderID" = 1;
