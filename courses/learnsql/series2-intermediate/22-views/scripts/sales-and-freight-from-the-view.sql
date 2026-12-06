SELECT ROUND(SUM("UnitPrice" * "Quantity"
         * (1 - "Discount")), 2) AS "Sales",
       ROUND(SUM("Freight"), 2) AS "Freight"
FROM order_lines;
