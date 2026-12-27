-- Lesson 22: the same customers, with a join and DISTINCT.
SELECT DISTINCT c."CustomerID", c."CompanyName"
FROM {company}."Customers" c
JOIN {company}."Orders" o ON o."CustomerID" = c."CustomerID"
JOIN {company}."Order Details" d ON d."OrderID" = o."OrderID"
WHERE d."ProductID" = 1 AND o."OrderDate" >= TIMESTAMP '2024-01-01 00:00:00'
