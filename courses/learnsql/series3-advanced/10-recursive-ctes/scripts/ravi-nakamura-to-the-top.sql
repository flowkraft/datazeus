WITH RECURSIVE chain AS (
  SELECT "EmployeeID", "FirstName" || ' ' || "LastName" AS "Name",
         "Title", "ReportsTo", 0 AS "Steps"
  FROM "Employees"
  WHERE "EmployeeID" = 25
  UNION ALL
  SELECT m."EmployeeID", m."FirstName" || ' ' || m."LastName",
         m."Title", m."ReportsTo", c."Steps" + 1
  FROM "Employees" m
  JOIN chain c ON m."EmployeeID" = c."ReportsTo"
)
SELECT "Steps", "Name", "Title"
FROM chain
ORDER BY "Steps";
