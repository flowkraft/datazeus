WITH ordered AS (
  SELECT EXTRACT(YEAR FROM o."OrderDate") AS "Year",
         SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS v
  FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
  GROUP BY EXTRACT(YEAR FROM o."OrderDate")
), invoiced AS (
  SELECT EXTRACT(YEAR FROM "InvoiceDate") AS "Year", SUM("Amount") AS a
  FROM "Invoices" GROUP BY EXTRACT(YEAR FROM "InvoiceDate")
)
SELECT o."Year", ROUND(o.v, 2) AS "Ordered", i.a AS "Invoiced", ROUND(o.v - i.a, 2) AS "Gap"
FROM ordered o JOIN invoiced i ON i."Year" = o."Year"
ORDER BY o."Year";
