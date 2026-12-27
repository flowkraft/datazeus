WITH invoiced AS (
  SELECT "OrderID",
         LEAD("OrderID") OVER (ORDER BY "OrderID") AS "Next"
  FROM "Invoices"
)
SELECT "OrderID" + 1 AS "Gap from", "Next" - 1 AS "Gap to",
       "Next" - "OrderID" - 1 AS "Missing"
FROM invoiced
WHERE "Next" - "OrderID" > 1
ORDER BY "Gap from";
