SELECT e."FirstName",
  EXISTS (SELECT 1 FROM "Employees" x
          WHERE x."ReportsTo" = e."EmployeeID")
    AS "EXISTS",
  NOT EXISTS (SELECT 1 FROM "Employees" x
              WHERE x."ReportsTo" = e."EmployeeID")
    AS "NOT EXISTS"
FROM "Employees" e
WHERE e."EmployeeID" = 27;
