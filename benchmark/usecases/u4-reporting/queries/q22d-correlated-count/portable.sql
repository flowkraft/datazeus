-- Lesson 22: each customer's number of orders, with a subquery per customer.
SELECT c."CustomerID", (SELECT COUNT(*) FROM {company}."Orders" o WHERE o."CustomerID" = c."CustomerID") AS orders
FROM {company}."Customers" c
