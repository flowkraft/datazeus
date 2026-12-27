-- Lesson 18, the fast way: the orders of 2023 are picked first, then summed.
SELECT o."CustomerID" AS customer_id, SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS revenue
FROM {company}."Orders" o
JOIN {company}."Order Details" d ON d."OrderID" = o."OrderID"
WHERE o."OrderDate" >= TIMESTAMP '2023-01-01 00:00:00' AND o."OrderDate" < TIMESTAMP '2024-01-01 00:00:00'
GROUP BY o."CustomerID"
