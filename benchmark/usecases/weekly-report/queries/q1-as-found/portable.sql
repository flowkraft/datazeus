-- As found: the week is picked in HAVING, after the grouping, and through a function on "OrderDate".
SELECT CAST("OrderDate" AS DATE) AS "Day",
       COUNT(*) AS "Orders",
       SUM("Freight") AS "Freight"
FROM {company}."Orders"
GROUP BY CAST("OrderDate" AS DATE)
HAVING CAST("OrderDate" AS DATE) BETWEEN DATE '2023-03-06' AND DATE '2023-03-12'
ORDER BY "Day"
