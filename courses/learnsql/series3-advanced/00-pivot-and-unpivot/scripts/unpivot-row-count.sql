SELECT COUNT(*) AS "Rows"
FROM (UNPIVOT "Orders"
      ON "OrderDate",
         "RequiredDate",
         "ShippedDate"
      INTO NAME "Event" VALUE "Date");
