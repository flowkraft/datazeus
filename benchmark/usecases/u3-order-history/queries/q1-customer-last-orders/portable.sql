-- A customer's last 20 orders, newest first. The customer is the one of order 5000, which every scale has (customer
-- ids differ between scales). OrderID breaks ties, so every engine returns the same 20 rows.
SELECT o."OrderID", o."OrderDate", o."Status", o."Freight"
FROM {company}."Orders" o
WHERE o."CustomerID" = (SELECT x."CustomerID" FROM {company}."Orders" x WHERE x."OrderID" = 5000)
ORDER BY o."OrderDate" DESC, o."OrderID" DESC
FETCH FIRST 20 ROWS ONLY
