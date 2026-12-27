-- Lesson 22: the same customers, with EXISTS.
SELECT c."CustomerID", c."CompanyName"
FROM {company}."Customers" c
WHERE EXISTS (
    SELECT 1
    FROM {company}."Orders" o
    JOIN {company}."Order Details" d ON d."OrderID" = o."OrderID"
    WHERE o."CustomerID" = c."CustomerID" AND d."ProductID" = 1 AND o."OrderDate" >= TIMESTAMP '2024-01-01 00:00:00'
)
