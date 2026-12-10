SELECT "CompanyName",
       CONCAT_WS(', ', "Address", "City", "Region", "PostalCode") AS "Label"
FROM "Customers"
ORDER BY "CustomerID"
LIMIT 3;
