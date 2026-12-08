SELECT e."FirstName" || ' ' || e."LastName" AS "Employee",
       m."FirstName" || ' ' || m."LastName" AS "Manager",
       g."FirstName" || ' ' || g."LastName" AS "Manager's manager"
FROM "Employees" e
LEFT JOIN "Employees" m ON m."EmployeeID" = e."ReportsTo"
LEFT JOIN "Employees" g ON g."EmployeeID" = m."ReportsTo"
WHERE e."Title" = 'Warehouse Operative'
ORDER BY e."EmployeeID";
