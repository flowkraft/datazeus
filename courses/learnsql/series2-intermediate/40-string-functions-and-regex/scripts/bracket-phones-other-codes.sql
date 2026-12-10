SELECT "CompanyName", "Country", "Phone"
FROM "Customers"
WHERE "Phone" LIKE '(%'
  AND "Phone" NOT LIKE '(__) %'
ORDER BY "CustomerID";
