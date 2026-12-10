SELECT COUNT("Address" || ', ' || "City"
  || ', ' || "Region"
  || ', ' || "PostalCode") AS "Labels"
FROM "Customers";
