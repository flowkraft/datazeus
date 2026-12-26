WITH order_values AS (
  SELECT o."OrderID", o."OrderDate", o."Status",
         SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS v
  FROM "Orders" o
  JOIN "Order Details" d ON d."OrderID" = o."OrderID"
  WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
  GROUP BY o."OrderID", o."OrderDate", o."Status"
), not_invoiced AS (
  SELECT p.v,
         CASE WHEN p."Status" = 'Shipped' AND p."OrderDate" >= DATE '2024-03-04'
               AND p."OrderDate" < DATE '2024-08-31' THEN 'the outage'
              WHEN p."Status" = 'Shipped' THEN 'a lapse outside it'
              WHEN p."Status" = 'Open' AND p."OrderDate" >= DATE '2024-12-01'
                   THEN 'open: placed in December'
              WHEN p."Status" = 'Open' THEN 'open: placed before November'
              ELSE 'cancelled' END AS "Row"
  FROM order_values p
  WHERE NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = p."OrderID")
), gap_rows AS (
  SELECT "Row", COUNT(*) AS "Orders", SUM(v) AS v
  FROM not_invoiced
  GROUP BY "Row"
  UNION ALL
  SELECT 'Dec 2023 orders invoiced in 2024', COUNT(*), -SUM(i."Amount")
  FROM "Invoices" i JOIN "Orders" o ON o."OrderID" = i."OrderID"
  WHERE i."InvoiceDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2024-01-01'
  UNION ALL
  SELECT 'invoices round each line', 0, SUM(p.v) - SUM(i."Amount")
  FROM order_values p JOIN "Invoices" i ON i."OrderID" = p."OrderID"
)
SELECT COALESCE("Row", 'the 2024 gap') AS "Row", SUM("Orders") AS "Orders",
       ROUND(SUM(v), 2) AS "Amount"
FROM gap_rows
GROUP BY ROLLUP ("Row")
ORDER BY GROUPING("Row"), SUM(v) DESC;
