SELECT e."FirstName",
  e."EmployeeID" IN (SELECT x."ReportsTo"
                     FROM "Employees" x)
    AS "IN",
  e."EmployeeID" NOT IN (SELECT x."ReportsTo"
                         FROM "Employees" x)
    AS "NOT IN"
FROM "Employees" e
WHERE e."EmployeeID" = 27;
