WITH weeks AS (
  SELECT CAST(date_trunc('week', "OrderDate") AS DATE) AS "Week",
         SUM(CASE WHEN "Status" = 'Shipped' AND "ShippedDate" IS NULL
             THEN 1 ELSE 0 END) AS "No ship date"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2024-01-01'
  GROUP BY "Week"
), marked AS (
  SELECT *, CASE WHEN ("No ship date" > 0)
                    = (LAG("No ship date") OVER (ORDER BY "Week") > 0)
            THEN 0 ELSE 1 END AS "Changes"
  FROM weeks
), numbered AS (
  SELECT *, SUM("Changes") OVER (ORDER BY "Week") AS "Run"
  FROM marked
)
SELECT "Run", MIN("Week") AS "From", MAX("Week") AS "To",
       COUNT(*) AS "Weeks", SUM("No ship date") AS "Orders"
FROM numbered GROUP BY "Run" ORDER BY "Run";
