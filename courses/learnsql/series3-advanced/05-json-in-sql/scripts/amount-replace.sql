SELECT SUM(CAST(item ->> 'qty' AS INTEGER)
        * CAST(REPLACE(item ->> 'unit_price',
                       ',', '.')
               AS DECIMAL(10,2))) AS "Amount"
FROM (SELECT unnest(CAST(CAST("Payload" AS JSON)
                         -> 'items' AS JSON[]))
               AS item
      FROM "WebOrders"
      WHERE "WebOrderID" = 1) AS i;
