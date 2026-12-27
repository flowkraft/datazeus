SELECT "OrderID", "Event", "Date"
FROM (UNPIVOT "Orders"
      ON "OrderDate", "RequiredDate", "ShippedDate"
      INTO NAME "Event" VALUE "Date")
WHERE "OrderID" = 7619
ORDER BY "Event";
