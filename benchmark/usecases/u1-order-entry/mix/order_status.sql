-- A clerk looks up an order by its number: the order and its lines (read only).
-- param order = key(company.Orders.OrderID)
SELECT o."OrderID", o."CustomerID", o."OrderDate", o."Status", o."ShippedDate" FROM {company}."Orders" o WHERE o."OrderID" = :order;
SELECT d."ProductID", d."Quantity", d."UnitPrice", d."Discount" FROM {company}."Order Details" d WHERE d."OrderID" = :order;
