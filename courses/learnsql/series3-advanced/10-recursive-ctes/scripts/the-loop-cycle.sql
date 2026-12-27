WITH RECURSIVE chain AS (
  SELECT "EmployeeID", "FirstName" || ' ' || "LastName" AS "Name",
         "ReportsTo"
  FROM "Employees"
  WHERE "EmployeeID" = 28
  UNION ALL
  SELECT m."EmployeeID", m."FirstName" || ' ' || m."LastName",
         m."ReportsTo"
  FROM "Employees" m
  JOIN chain c ON m."EmployeeID" = c."ReportsTo"
) CYCLE "EmployeeID" SET "Loop" USING "Visited"
SELECT "Name", "Loop"
FROM chain;
