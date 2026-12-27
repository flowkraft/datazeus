SELECT o."Status", COUNT(*) AS "Orders"
FROM "Orders" o
LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID"
WHERE i."OrderID" IS NULL
  AND o."OrderID" <= 9949
GROUP BY o."Status"
ORDER BY "Orders" DESC;
