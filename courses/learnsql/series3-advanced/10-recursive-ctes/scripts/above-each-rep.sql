WITH RECURSIVE above AS (
  SELECT "EmployeeID" AS "Rep", "ReportsTo" AS "Manager"
  FROM "Employees"
  WHERE "EmployeeID" IN (SELECT "EmployeeID" FROM "Orders")
  UNION ALL
  SELECT a."Rep", e."ReportsTo"
  FROM above a
  JOIN "Employees" e ON e."EmployeeID" = a."Manager"
  WHERE e."ReportsTo" IS NOT NULL
)
SELECT "Rep", "Manager"
FROM above
ORDER BY "Rep", "Manager";
