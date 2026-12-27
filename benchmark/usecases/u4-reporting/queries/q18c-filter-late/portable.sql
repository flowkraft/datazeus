-- Lesson 18, the slow way: every customer's revenue for every year is summed, and only then is 2023 kept.
SELECT t.customer_id, t.revenue
FROM (
    SELECT o."CustomerID" AS customer_id, EXTRACT(YEAR FROM o."OrderDate") AS order_year,
           SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS revenue
    FROM {company}."Orders" o
    JOIN {company}."Order Details" d ON d."OrderID" = o."OrderID"
    GROUP BY o."CustomerID", EXTRACT(YEAR FROM o."OrderDate")
) t
WHERE t.order_year = 2023
