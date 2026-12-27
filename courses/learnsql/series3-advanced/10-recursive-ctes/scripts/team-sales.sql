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
SELECT m."FirstName" || ' ' || m."LastName" AS "Manager",
       COUNT(DISTINCT a."Rep") AS "Reps",
       SUM(ROUND(d."UnitPrice" * d."Quantity" * (1 - d."Discount"), 2)) AS "Team sales 2024"
FROM above a
JOIN "Employees" m ON m."EmployeeID" = a."Manager"
JOIN "Orders" o ON o."EmployeeID" = a."Rep"
JOIN "Order Details" d ON d."OrderID" = o."OrderID"
WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
GROUP BY m."EmployeeID", m."FirstName", m."LastName"
ORDER BY m."EmployeeID";
