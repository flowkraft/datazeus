-- Lesson 22: the same counts, with an outer join and GROUP BY (a customer without orders counts 0 in both).
SELECT c."CustomerID", COUNT(o."OrderID") AS orders
FROM {company}."Customers" c
LEFT JOIN {company}."Orders" o ON o."CustomerID" = c."CustomerID"
GROUP BY c."CustomerID"
