SELECT e."EmployeeID", e."FirstName" || ' ' || e."LastName" AS "Employee",
       e."ReportsTo", t."Team size"
FROM "Employees" e
JOIN (SELECT "ReportsTo", COUNT(*) AS "Team size"
      FROM "Employees" GROUP BY "ReportsTo") t
  ON t."ReportsTo" = e."ReportsTo"
ORDER BY e."EmployeeID";
