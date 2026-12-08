SELECT e."FirstName" || ' ' || e."LastName" AS "Employee",
       m."FirstName" || ' ' || m."LastName" AS "Manager"
FROM "Employees" e
JOIN "Employees" m ON m."EmployeeID" = e."ReportsTo"
WHERE m."ReportsTo" = e."EmployeeID"
ORDER BY e."EmployeeID";
