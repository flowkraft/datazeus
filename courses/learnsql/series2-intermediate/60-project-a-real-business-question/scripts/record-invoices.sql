WITH new_invoices AS (
  SELECT o."OrderID", CAST(o."ShippedDate" AS DATE) AS "InvoiceDate",
         SUM(ROUND(d."UnitPrice" * d."Quantity" * (1 - d."Discount"), 2)) AS "Amount",
         o."Freight"
  FROM "Orders" o
  JOIN "Order Details" d ON d."OrderID" = o."OrderID"
  LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID"
  WHERE o."ShippedDate" IS NOT NULL
    AND i."InvoiceID" IS NULL
  GROUP BY o."OrderID", o."ShippedDate", o."Freight"
)
INSERT INTO "Invoices" ("InvoiceID", "OrderID", "InvoiceDate", "Amount", "Freight")
SELECT (SELECT MAX("InvoiceID") FROM "Invoices") + ROW_NUMBER() OVER (ORDER BY "OrderID"),
       "OrderID", "InvoiceDate", "Amount", "Freight"
FROM new_invoices;
COMMIT;
