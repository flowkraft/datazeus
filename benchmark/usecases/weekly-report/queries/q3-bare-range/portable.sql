-- The week as a range on the bare column (lesson 20): an index on "OrderDate" can find it.
SELECT CAST("OrderDate" AS DATE) AS "Day",
       COUNT(*) AS "Orders",
       SUM("Freight") AS "Freight"
FROM {company}."Orders"
WHERE "OrderDate" >= DATE '2023-03-06'
  AND "OrderDate" < DATE '2023-03-13'
GROUP BY CAST("OrderDate" AS DATE)
ORDER BY "Day"
