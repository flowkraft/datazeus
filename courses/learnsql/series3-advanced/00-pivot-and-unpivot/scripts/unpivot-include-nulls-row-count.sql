SELECT COUNT(*) AS "Rows"
FROM "Orders"
UNPIVOT INCLUDE NULLS ("Date" FOR "Event"
  IN ("OrderDate",
      "RequiredDate",
      "ShippedDate"));
