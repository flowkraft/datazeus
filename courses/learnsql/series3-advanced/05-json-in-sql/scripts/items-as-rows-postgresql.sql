SELECT item ->> 'sku' AS "sku",
       item ->> 'qty' AS "qty",
       item ->> 'unit_price' AS "unit_price"
FROM (SELECT json_array_elements(
        CAST("Payload" AS JSON) -> 'items')
               AS item
      FROM "WebOrders"
      WHERE "WebOrderID" = 1) AS i;
