SELECT '[' || "ContactName" || ']' AS "As written", length("ContactName") AS "Length",
       length(replace(trim("ContactName"), '  ', ' ')) AS "Cleaned length"
FROM "Customers"
WHERE "ContactName" <> replace(trim("ContactName"), '  ', ' ')
ORDER BY "CustomerID";
