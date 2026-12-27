WITH payloads AS (
  SELECT "OrderID", CAST("Payload" AS JSON) AS p
  FROM "WebOrders"
  WHERE "Payload" IS JSON
)
SELECT COUNT(DISTINCT w."OrderID") AS "Orders"
FROM payloads w
LEFT JOIN LATERAL
  json_array_elements(w.p -> 'items') AS i(item)
  ON true;
