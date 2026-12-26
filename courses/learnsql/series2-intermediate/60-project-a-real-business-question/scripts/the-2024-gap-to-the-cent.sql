WITH order_values AS (
  SELECT o."OrderID", o."OrderDate", o."Status",
         SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS v
  FROM "Orders" o
  JOIN "Order Details" d ON d."OrderID" = o."OrderID"
  WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
  GROUP BY o."OrderID", o."OrderDate", o."Status"
), gap_rows AS (
  SELECT p."OrderID", p.v,
         CASE WHEN p."Status" = 'Shipped' AND p."OrderDate" >= DATE '2024-03-04'
               AND p."OrderDate" < DATE '2024-08-31' THEN 'the outage'
              WHEN p."Status" = 'Shipped' THEN 'a lapse outside it'
              WHEN p."Status" = 'Open' AND p."OrderDate" >= DATE '2024-12-01'
                   THEN 'open: placed in December'
              WHEN p."Status" = 'Open' THEN 'open: placed before November'
              ELSE 'cancelled' END AS "Row"
  FROM order_values p
  WHERE NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = p."OrderID")
  UNION ALL
  SELECT i."OrderID", -i."Amount", 'Dec 2023 orders invoiced in 2024'
  FROM "Invoices" i JOIN "Orders" o ON o."OrderID" = i."OrderID"
  WHERE i."InvoiceDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2024-01-01'
  UNION ALL
  SELECT NULL, p.v - i."Amount", 'invoices round each line'
  FROM order_values p JOIN "Invoices" i ON i."OrderID" = p."OrderID"
)
SELECT COALESCE("Row", 'the 2024 gap') AS "Row", COUNT("OrderID") AS "Orders",
       ROUND(SUM(v), 2) AS "Amount"
FROM gap_rows
GROUP BY ROLLUP ("Row")
ORDER BY GROUPING("Row"), SUM(v) DESC;
