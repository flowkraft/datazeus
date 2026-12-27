SELECT item ->> 'sku' AS "sku",
       item ->> 'qty' AS "qty",
       item ->> 'unit_price' AS "unit_price"
FROM (SELECT unnest(CAST(CAST("Payload" AS JSON)
                         -> 'items' AS JSON[]))
               AS item
      FROM "WebOrders"
      WHERE "WebOrderID" = 1) AS i;
