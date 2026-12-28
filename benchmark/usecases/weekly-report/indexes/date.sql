-- The same key, and an index on "OrderDate": the one change this set measures.
ALTER TABLE {company}."Orders" ADD PRIMARY KEY ("OrderID");
CREATE INDEX "Orders_OrderDate" ON {company}."Orders" ("OrderDate");
