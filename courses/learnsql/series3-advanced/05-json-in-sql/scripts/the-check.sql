WITH items AS (
  SELECT "OrderID",
         unnest(CAST(CAST("Payload" AS JSON) -> 'items' AS JSON[])) AS item
  FROM "WebOrders"
  WHERE json_valid("Payload")
)
SELECT COUNT(DISTINCT i."OrderID") AS "Orders",
       COUNT(*) AS "Lines sent", COUNT(d."OrderID") AS "Found in Order Details"
FROM items i
LEFT JOIN "Order Details" d
  ON d."OrderID" = i."OrderID"
 AND d."ProductID" = CAST(SUBSTRING(i.item ->> 'sku', 2) AS INTEGER)
 AND d."Quantity" = CAST(i.item ->> 'qty' AS INTEGER)
 AND d."UnitPrice" = CAST(REPLACE(i.item ->> 'unit_price', ',', '.') AS DECIMAL(10,2));
