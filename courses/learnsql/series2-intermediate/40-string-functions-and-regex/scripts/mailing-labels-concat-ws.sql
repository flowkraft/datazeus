SELECT COUNT(CONCAT_WS(', ',
  "Address", "City", "Region", "PostalCode"))
  AS "Labels"
FROM "Customers";
