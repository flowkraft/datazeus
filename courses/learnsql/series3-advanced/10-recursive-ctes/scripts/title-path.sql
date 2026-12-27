WITH RECURSIVE org AS (
  SELECT "EmployeeID", CAST("Title" AS VARCHAR) AS "Path"
  FROM "Employees"
  WHERE "ReportsTo" IS NULL
  UNION ALL
  SELECT e."EmployeeID", o."Path" || ' > ' || e."Title"
  FROM "Employees" e
  JOIN org o ON e."ReportsTo" = o."EmployeeID"
)
SELECT "Path"
FROM org
ORDER BY "Path";
