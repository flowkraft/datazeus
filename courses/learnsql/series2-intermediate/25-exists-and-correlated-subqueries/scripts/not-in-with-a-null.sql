SELECT 4 NOT IN (1, 2)       AS "Without NULL",
       4 NOT IN (1, 2, NULL) AS "With NULL";
