WITH RECURSIVE chain AS (
  SELECT "EmployeeID", "FirstName" || ' ' || "LastName" AS "Name",
         "ReportsTo"
  FROM "Employees"
  WHERE "EmployeeID" = 28
  UNION
  SELECT m."EmployeeID", m."FirstName" || ' ' || m."LastName",
         m."ReportsTo"
  FROM "Employees" m
  JOIN chain c ON m."EmployeeID" = c."ReportsTo"
)
SELECT "Name"
FROM chain;
