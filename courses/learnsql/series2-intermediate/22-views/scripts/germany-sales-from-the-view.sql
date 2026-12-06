SELECT ROUND(SUM("UnitPrice" * "Quantity"
         * (1 - "Discount")), 2) AS "Sales"
FROM order_lines
WHERE "ShipCountry" = 'Germany';
