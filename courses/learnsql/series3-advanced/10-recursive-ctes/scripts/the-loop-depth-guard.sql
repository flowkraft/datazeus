WITH RECURSIVE chain AS (
  SELECT "EmployeeID", "FirstName" || ' ' || "LastName" AS "Name",
         "ReportsTo", 0 AS "Steps"
  FROM "Employees"
  WHERE "EmployeeID" = 28
  UNION ALL
  SELECT m."EmployeeID", m."FirstName" || ' ' || m."LastName",
         m."ReportsTo", c."Steps" + 1
  FROM "Employees" m
  JOIN chain c ON m."EmployeeID" = c."ReportsTo"
  WHERE c."Steps" < 5
)
SELECT "Steps", "Name"
FROM chain
ORDER BY "Steps";
