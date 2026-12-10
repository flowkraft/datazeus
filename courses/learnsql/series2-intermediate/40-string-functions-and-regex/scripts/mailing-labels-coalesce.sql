SELECT COUNT("Address" || ', ' || "City"
  || COALESCE(', ' || "Region", '')
  || ', ' || "PostalCode") AS "Labels"
FROM "Customers";
