SELECT "WebOrderID", "OrderID", "Why"
FROM (SELECT "WebOrderID", "OrderID",
             CASE WHEN NOT json_valid("Payload") THEN 'not valid JSON'
                  WHEN json_array_length(CAST("Payload" AS JSON) -> 'items') = 0
                  THEN 'no items' END AS "Why"
      FROM "WebOrders") AS w
WHERE "Why" IS NOT NULL
ORDER BY "WebOrderID";
