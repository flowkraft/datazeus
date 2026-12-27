-- The keys of every copied table. (Index set none: no file, the copies have no index at all.)
ALTER TABLE {company}."Orders" ADD PRIMARY KEY ("OrderID");
ALTER TABLE {company}."Order Details" ADD PRIMARY KEY ("OrderID", "ProductID");
ALTER TABLE {company}."OrderStatusHistory" ADD PRIMARY KEY ("StatusChangeID");
ALTER TABLE {company}."Invoices" ADD PRIMARY KEY ("InvoiceID");
ALTER TABLE {company}."Products" ADD PRIMARY KEY ("ProductID");
ALTER TABLE {company}."Customers" ADD PRIMARY KEY ("CustomerID");
ALTER TABLE {company}."Employees" ADD PRIMARY KEY ("EmployeeID");
ALTER TABLE {company}."CourierConfirmations" ADD PRIMARY KEY ("ConfirmationID");
ALTER TABLE {bench}."Warehouses" ADD PRIMARY KEY ("WarehouseID");
ALTER TABLE {bench}."WarehouseStock" ADD PRIMARY KEY ("ProductID", "WarehouseID");
ALTER TABLE {bench}."Payments" ADD PRIMARY KEY ("PaymentID");
ALTER TABLE {bench}."LedgerEntries" ADD PRIMARY KEY ("EntryID");
ALTER TABLE {bench}."LedgerLines" ADD PRIMARY KEY ("EntryID", "LineNo");
