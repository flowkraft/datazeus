WITH RECURSIVE org AS (
  SELECT "EmployeeID", "FirstName" || ' ' || "LastName" AS "Name",
         0 AS "Depth"
  FROM "Employees"
  WHERE "ReportsTo" IS NULL
  UNION ALL
  SELECT e."EmployeeID", e."FirstName" || ' ' || e."LastName",
         o."Depth" + 1
  FROM "Employees" e
  JOIN org o ON e."ReportsTo" = o."EmployeeID"
)
SELECT "Depth", "Name"
FROM org
ORDER BY "Depth", "EmployeeID";
