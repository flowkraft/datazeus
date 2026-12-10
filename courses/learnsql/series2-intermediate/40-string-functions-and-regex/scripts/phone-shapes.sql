SELECT regexp_replace("Phone", '[0-9]', '9', 'g') AS "Shape", COUNT(*) AS "Phones"
FROM "Customers"
GROUP BY 1
ORDER BY 2 DESC, 1;
