WITH firsts AS (
  SELECT "CustomerID", MIN("OrderDate") AS "First order"
  FROM "Orders"
  WHERE "Status" <> 'Cancelled'
  GROUP BY "CustomerID"
)
SELECT EXTRACT(YEAR FROM "First order") AS "Year",
       COUNT(*) AS "New customers?"
FROM firsts
GROUP BY "Year"
ORDER BY "Year";
