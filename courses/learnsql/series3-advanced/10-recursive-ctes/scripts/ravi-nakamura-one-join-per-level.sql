SELECT e."FirstName" || ' ' || e."LastName" AS "Employee",
       m1."FirstName" || ' ' || m1."LastName" AS "Level 1",
       m2."FirstName" || ' ' || m2."LastName" AS "Level 2",
       m3."FirstName" || ' ' || m3."LastName" AS "Level 3",
       m4."FirstName" || ' ' || m4."LastName" AS "Level 4",
       m5."FirstName" || ' ' || m5."LastName" AS "Level 5"
FROM "Employees" e
LEFT JOIN "Employees" m1 ON m1."EmployeeID" = e."ReportsTo"
LEFT JOIN "Employees" m2 ON m2."EmployeeID" = m1."ReportsTo"
LEFT JOIN "Employees" m3 ON m3."EmployeeID" = m2."ReportsTo"
LEFT JOIN "Employees" m4 ON m4."EmployeeID" = m3."ReportsTo"
LEFT JOIN "Employees" m5 ON m5."EmployeeID" = m4."ReportsTo"
WHERE e."FirstName" = 'Ravi' AND e."LastName" = 'Nakamura';
