WITH payloads AS (
  SELECT "OrderID", CAST("Payload" AS JSON) AS p
  FROM "WebOrders"
  WHERE json_valid("Payload")
)
SELECT COUNT(DISTINCT w."OrderID") AS "Orders"
FROM payloads w
LEFT JOIN LATERAL
  (SELECT unnest(CAST(w.p -> 'items' AS JSON[])) AS item) AS i
  ON true;
