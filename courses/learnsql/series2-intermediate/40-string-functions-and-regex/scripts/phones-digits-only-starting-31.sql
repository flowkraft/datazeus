SELECT "CustomerID", "Country", "Phone",
       regexp_replace("Phone", '[^0-9]', '', 'g') AS "Digits"
FROM "Customers"
WHERE regexp_replace("Phone", '[^0-9]', '', 'g') LIKE '31%'
ORDER BY "CustomerID";
