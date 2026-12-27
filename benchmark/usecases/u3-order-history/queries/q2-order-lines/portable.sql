-- One order's lines with their product names (order 5000, which every scale has).
SELECT d."ProductID", p."ProductName", d."UnitPrice", d."Quantity", d."Discount"
FROM {company}."Order Details" d
JOIN {company}."Products" p ON p."ProductID" = d."ProductID"
WHERE d."OrderID" = 5000
ORDER BY d."ProductID"
