-- Filter early: the same condition in WHERE, before the grouping (lesson 25). The column is still inside a function.
SELECT CAST("OrderDate" AS DATE) AS "Day",
       COUNT(*) AS "Orders",
       SUM("Freight") AS "Freight"
FROM {company}."Orders"
WHERE CAST("OrderDate" AS DATE) BETWEEN DATE '2023-03-06' AND DATE '2023-03-12'
GROUP BY CAST("OrderDate" AS DATE)
ORDER BY "Day"
