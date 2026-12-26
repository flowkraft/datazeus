-- The primary key and an index on the column the query groups by.
ALTER TABLE {company}."Orders" ADD PRIMARY KEY ("OrderID");
CREATE INDEX sample_orders_date ON {company}."Orders" ("OrderDate");
