SELECT c."CompanyName", ROUND(t."Total", 2) AS "Total"
FROM customer_totals t
JOIN "Customers" c
  ON c."CustomerID" = t."CustomerID"
ORDER BY t."Total" DESC
LIMIT 3;
