SELECT CAST(d.day AS DATE) AS "Day"
FROM generate_series(TIMESTAMP '2020-01-01', TIMESTAMP '2024-12-31',
                     INTERVAL '1 day') AS d(day)
LEFT JOIN "Orders" o ON CAST(o."OrderDate" AS DATE) = CAST(d.day AS DATE)
WHERE o."OrderID" IS NULL
ORDER BY "Day";
