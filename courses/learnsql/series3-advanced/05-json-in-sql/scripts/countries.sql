SELECT CAST("Payload" AS JSON) -> 'ship_to' ->> 'country' AS "Country",
       COUNT(*) AS "Orders"
FROM "WebOrders"
WHERE json_valid("Payload")
GROUP BY "Country"
ORDER BY "Orders" DESC;
