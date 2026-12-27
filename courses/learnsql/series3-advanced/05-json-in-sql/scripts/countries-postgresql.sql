SELECT CAST("Payload" AS JSON) -> 'ship_to' ->> 'country' AS "Country",
       COUNT(*) AS "Orders"
FROM "WebOrders"
WHERE "Payload" IS JSON
GROUP BY "Country"
ORDER BY "Orders" DESC;
