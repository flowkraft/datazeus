EXPLAIN ANALYZE
SELECT EXTRACT(MONTH FROM o."OrderDate") AS "Month",
       ROUND(SUM(od."UnitPrice" * od."Quantity"
                 * (1 - od."Discount")), 2) AS "Revenue"
FROM "Orders" o
JOIN "Order Details" od ON od."OrderID" = o."OrderID"
WHERE EXTRACT(YEAR FROM o."OrderDate") = 2023
  AND o."Status" <> 'Cancelled'
GROUP BY "Month"
ORDER BY "Month";
