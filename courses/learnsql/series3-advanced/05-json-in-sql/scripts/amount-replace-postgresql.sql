SELECT SUM(CAST(item ->> 'qty' AS INTEGER)
        * CAST(REPLACE(item ->> 'unit_price',
                       ',', '.')
               AS DECIMAL(10,2))) AS "Amount"
FROM (SELECT json_array_elements(
        CAST("Payload" AS JSON) -> 'items')
               AS item
      FROM "WebOrders"
      WHERE "WebOrderID" = 1) AS i;
