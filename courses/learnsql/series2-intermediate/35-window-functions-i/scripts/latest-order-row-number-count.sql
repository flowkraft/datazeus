WITH numbered AS (
  SELECT ROW_NUMBER() OVER (PARTITION BY "CustomerID"
    ORDER BY "OrderDate" DESC, "OrderID" DESC) AS rn
  FROM "Orders")
SELECT COUNT(*) AS "Rows"
FROM numbered WHERE rn = 1;
