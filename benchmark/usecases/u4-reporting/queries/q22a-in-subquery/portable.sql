-- Lesson 22: the customers who bought product 1 since 2024, with IN.
SELECT c."CustomerID", c."CompanyName"
FROM {company}."Customers" c
WHERE c."CustomerID" IN (
    SELECT o."CustomerID"
    FROM {company}."Orders" o
    JOIN {company}."Order Details" d ON d."OrderID" = o."OrderID"
    WHERE d."ProductID" = 1 AND o."OrderDate" >= TIMESTAMP '2024-01-01 00:00:00'
)
