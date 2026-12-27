-- Lesson 18, the slow way: the column is hidden inside a function, so an index on OrderDate cannot help.
SELECT COUNT(*) AS orders, SUM(o."Freight") AS freight
FROM {company}."Orders" o
WHERE EXTRACT(YEAR FROM o."OrderDate") = 2023
