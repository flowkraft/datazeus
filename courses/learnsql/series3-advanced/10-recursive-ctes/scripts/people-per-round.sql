WITH RECURSIVE org AS (
  SELECT "EmployeeID", 0 AS "Depth"
  FROM "Employees"
  WHERE "ReportsTo" IS NULL
  UNION ALL
  SELECT e."EmployeeID", o."Depth" + 1
  FROM "Employees" e
  JOIN org o ON e."ReportsTo" = o."EmployeeID"
)
SELECT "Depth", COUNT(*) AS "People"
FROM org
GROUP BY "Depth"
ORDER BY "Depth";
