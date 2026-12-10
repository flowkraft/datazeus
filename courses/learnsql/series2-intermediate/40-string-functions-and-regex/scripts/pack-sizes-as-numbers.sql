SELECT CAST(split_part("QuantityPerUnit", ' ', 1) AS INTEGER) AS "Pack size", COUNT(*) AS "Products"
FROM "Products"
GROUP BY 1
ORDER BY 1;
