SELECT count(DISTINCT o."OrderID") AS "Orders",
       ROUND(SUM(d."UnitPrice" * d."Quantity"
                 * (1 - d."Discount")), 2) AS "Value"
FROM "Orders" o
JOIN "Order Details" d
  ON d."OrderID" = o."OrderID"
LEFT JOIN "Invoices" i
  ON i."OrderID" = o."OrderID"
WHERE o."Status" = 'Shipped'
  AND o."OrderDate" >= DATE '2024-01-01'
  AND o."OrderDate" <  DATE '2025-01-01'
  AND i."InvoiceID" IS NULL;
