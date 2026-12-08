SELECT m."FirstName" || ' ' || m."LastName" AS "Employee",
       COUNT(e."EmployeeID") AS "Reports"
FROM "Employees" m
LEFT JOIN "Employees" e ON e."ReportsTo" = m."EmployeeID"
GROUP BY m."EmployeeID", m."FirstName", m."LastName"
ORDER BY "Reports", m."EmployeeID";
