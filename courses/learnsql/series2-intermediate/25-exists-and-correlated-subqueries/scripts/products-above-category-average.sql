SELECT COUNT(*) AS "Products"
FROM "Products" p
WHERE p."UnitPrice" >
  (SELECT AVG(q."UnitPrice")
   FROM "Products" q
   WHERE q."CategoryID" = p."CategoryID");
