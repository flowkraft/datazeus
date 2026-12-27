WITH payloads AS (
  SELECT CAST("Payload" AS JSON) AS p
  FROM "WebOrders"
  WHERE json_valid("Payload")
)
SELECT SUM(CASE WHEN (p -> 'ship_to') IS NULL THEN 1 ELSE 0 END) AS "No ship_to",
       SUM(CASE WHEN (p ->> 'ship_to') IS NULL THEN 1 ELSE 0 END) AS "No address"
FROM payloads;
