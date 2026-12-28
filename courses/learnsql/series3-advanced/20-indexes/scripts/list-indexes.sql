SELECT indexname, indexdef
FROM pg_indexes
WHERE schemaname = 'northwind_co_l'
  AND tablename = 'Orders';
