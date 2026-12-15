WITH lost AS (
  SELECT "OrderID" FROM "Orders"
  WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
    AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31'
),
courier AS (
  SELECT DISTINCT "OrderID" FROM "CourierConfirmations"
)
SELECT CASE WHEN c."OrderID" IS NULL THEN 'lost, no word'
            WHEN l."OrderID" IS NULL THEN 'confirmed, not lost'
            ELSE 'lost, confirmed' END AS "State",
       COUNT(*) AS "Orders"
FROM lost l
FULL OUTER JOIN courier c ON c."OrderID" = l."OrderID"
GROUP BY 1
ORDER BY "Orders" DESC;
