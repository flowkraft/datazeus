-- Lesson 18, the fast way: the same year as a range on the bare column (an index on OrderDate can be used).
SELECT COUNT(*) AS orders, SUM(o."Freight") AS freight
FROM {company}."Orders" o
WHERE o."OrderDate" >= TIMESTAMP '2023-01-01 00:00:00' AND o."OrderDate" < TIMESTAMP '2024-01-01 00:00:00'
