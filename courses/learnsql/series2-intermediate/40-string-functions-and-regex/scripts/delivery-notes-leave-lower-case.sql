SELECT COUNT(*) AS "Orders"
FROM "Orders"
WHERE lower("DeliveryNotes") LIKE '%leave%';
