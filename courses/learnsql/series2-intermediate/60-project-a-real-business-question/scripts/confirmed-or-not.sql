WITH outage AS (
  SELECT o."OrderID" FROM "Orders" o
  WHERE o."Status" = 'Shipped'
    AND o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31'
    AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
), checked AS (
  SELECT x."OrderID", CASE WHEN EXISTS (SELECT 1 FROM "CourierConfirmations" c
                                        WHERE c."OrderID" = x."OrderID")
                           THEN 'confirmed' ELSE 'never confirmed' END AS "Courier"
  FROM outage x
)
SELECT k."Courier", COUNT(DISTINCT k."OrderID") AS "Orders",
       ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Value"
FROM checked k JOIN "Order Details" d ON d."OrderID" = k."OrderID"
GROUP BY k."Courier" ORDER BY k."Courier";
