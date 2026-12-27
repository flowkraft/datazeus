-- A product's 20 most recent sales (product 1, which every scale has). A product is on an order once, so OrderID
-- breaks ties.
SELECT o."OrderID", o."OrderDate", o."CustomerID", d."Quantity", d."UnitPrice"
FROM {company}."Order Details" d
JOIN {company}."Orders" o ON o."OrderID" = d."OrderID"
WHERE d."ProductID" = 1
ORDER BY o."OrderDate" DESC, o."OrderID" DESC
FETCH FIRST 20 ROWS ONLY
