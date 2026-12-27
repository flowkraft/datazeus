-- The keys only. (Index set none: no file, the copies have no index at all.)
ALTER TABLE {company}."Orders" ADD PRIMARY KEY ("OrderID");
ALTER TABLE {company}."Order Details" ADD PRIMARY KEY ("OrderID", "ProductID");
ALTER TABLE {company}."Products" ADD PRIMARY KEY ("ProductID");
