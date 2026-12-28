WITH firsts AS (
  SELECT o."CustomerID", MIN(o."OrderDate") AS "First order"
  FROM "Orders" o
  WHERE o."Status" <> 'Cancelled'
  GROUP BY o."CustomerID"
)
SELECT EXTRACT(YEAR FROM f."First order") AS "Year",
       COUNT(*) AS "First orders",
       COUNT(*) FILTER (WHERE c."CreatedAt" >= DATE '2020-01-01')
         AS "Joined since 2020"
FROM firsts f JOIN "Customers" c ON c."CustomerID" = f."CustomerID"
GROUP BY "Year"
ORDER BY "Year";
