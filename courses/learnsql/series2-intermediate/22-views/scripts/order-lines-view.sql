CREATE VIEW order_lines AS
SELECT o."OrderID", o."CustomerID",
       o."ShipCountry", o."Freight",
       d."ProductID", d."UnitPrice",
       d."Quantity", d."Discount"
FROM "Orders" o
JOIN "Order Details" d
  ON d."OrderID" = o."OrderID";
