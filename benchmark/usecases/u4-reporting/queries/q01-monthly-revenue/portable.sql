-- Revenue per month, cancelled orders left out.
SELECT EXTRACT(YEAR FROM o."OrderDate") AS order_year, EXTRACT(MONTH FROM o."OrderDate") AS order_month,
       SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS revenue
FROM {company}."Orders" o
JOIN {company}."Order Details" d ON d."OrderID" = o."OrderID"
WHERE o."Status" <> 'Cancelled'
GROUP BY EXTRACT(YEAR FROM o."OrderDate"), EXTRACT(MONTH FROM o."OrderDate")
ORDER BY order_year, order_month
