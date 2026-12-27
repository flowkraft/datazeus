-- A new web-shop order in one transaction: the order, one or two lines (two products drawn apart; the same product
-- twice gives one line), the stock taken from one warehouse, the invoice and its ledger entry.
-- Stock: a product's Products row is updated first, a lock that queues every order of that product; then its bin in
-- the warehouse; then the product's stock is set back to the sum of its bins, so the warehouse stock always adds up.
-- The smaller product id always goes first, so two orders never wait on each other in a circle. A bin that would drop
-- under 10 units gets a delivery of 100 (a standing reorder): stock never runs out and never goes negative, and the
-- mix keeps the same shape for the whole run.
-- param order = seq(company.Orders.OrderID)
-- param change = seq(company.OrderStatusHistory.StatusChangeID)
-- param invoice = seq(company.Invoices.InvoiceID)
-- param entry = seq(bench.LedgerEntries.EntryID)
-- param customer = key(company.Customers.CustomerID)
-- param employee = key(company.Employees.EmployeeID)
-- param p1 = key(company.Products.ProductID)
-- param p2 = key(company.Products.ProductID)
-- param warehouse = key(bench.Warehouses.WarehouseID)
-- param qty = int(1,20)
-- param freight = int(5,50)
INSERT INTO {company}."Orders" ("OrderID", "CustomerID", "EmployeeID", "OrderDate", "ShipVia", "Freight", "Status", "Channel", "CreatedAt", "UpdatedAt")
VALUES (:order, :customer, :employee, CURRENT_TIMESTAMP, 1, :freight, 'Open', 'Web', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
INSERT INTO {company}."Order Details" ("OrderID", "ProductID", "UnitPrice", "Quantity", "Discount")
SELECT :order, p."ProductID", p."UnitPrice", :qty, 0 FROM {company}."Products" p WHERE p."ProductID" IN (:p1, :p2);
INSERT INTO {company}."OrderStatusHistory" ("StatusChangeID", "OrderID", "Status", "ChangedAt")
VALUES (:change, :order, 'Open', CURRENT_TIMESTAMP);
UPDATE {company}."Products" SET "UnitsInStock" = "UnitsInStock" WHERE "ProductID" = LEAST(:p1, :p2);
UPDATE {bench}."WarehouseStock"
SET "UnitsInStock" = CASE WHEN "UnitsInStock" >= :qty + 10 THEN "UnitsInStock" - :qty ELSE "UnitsInStock" - :qty + 100 END
WHERE "ProductID" = LEAST(:p1, :p2) AND "WarehouseID" = :warehouse;
UPDATE {company}."Products"
SET "UnitsInStock" = (SELECT SUM(w."UnitsInStock") FROM {bench}."WarehouseStock" w WHERE w."ProductID" = LEAST(:p1, :p2))
WHERE "ProductID" = LEAST(:p1, :p2);
UPDATE {company}."Products" SET "UnitsInStock" = "UnitsInStock" WHERE "ProductID" = GREATEST(:p1, :p2) AND :p1 <> :p2;
UPDATE {bench}."WarehouseStock"
SET "UnitsInStock" = CASE WHEN "UnitsInStock" >= :qty + 10 THEN "UnitsInStock" - :qty ELSE "UnitsInStock" - :qty + 100 END
WHERE "ProductID" = GREATEST(:p1, :p2) AND "WarehouseID" = :warehouse AND :p1 <> :p2;
UPDATE {company}."Products"
SET "UnitsInStock" = (SELECT SUM(w."UnitsInStock") FROM {bench}."WarehouseStock" w WHERE w."ProductID" = GREATEST(:p1, :p2))
WHERE "ProductID" = GREATEST(:p1, :p2) AND :p1 <> :p2;
INSERT INTO {company}."Invoices" ("InvoiceID", "OrderID", "InvoiceDate", "Amount", "Freight")
SELECT :invoice, :order, CURRENT_DATE, SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) + :freight, :freight
FROM {company}."Order Details" d WHERE d."OrderID" = :order;
INSERT INTO {bench}."LedgerEntries" ("EntryID", "EntryDate", "SourceType", "SourceID") VALUES (:entry, CURRENT_DATE, 'Invoice', :invoice);
INSERT INTO {bench}."LedgerLines" ("EntryID", "LineNo", "AccountID", "Debit", "Credit")
SELECT :entry, 1, 1100, i."Amount", 0 FROM {company}."Invoices" i WHERE i."InvoiceID" = :invoice
UNION ALL SELECT :entry, 2, 4000, 0, i."Amount" - i."Freight" FROM {company}."Invoices" i WHERE i."InvoiceID" = :invoice
UNION ALL SELECT :entry, 3, 4100, 0, i."Freight" FROM {company}."Invoices" i WHERE i."InvoiceID" = :invoice;
INSERT INTO {bench}."LedgerLines" ("EntryID", "LineNo", "AccountID", "Debit", "Credit")
SELECT :entry, 4, 5000, SUM(p."UnitCost" * d."Quantity"), 0
FROM {company}."Order Details" d JOIN {company}."Products" p ON p."ProductID" = d."ProductID" WHERE d."OrderID" = :order
UNION ALL
SELECT :entry, 5, 1200, 0, SUM(p."UnitCost" * d."Quantity")
FROM {company}."Order Details" d JOIN {company}."Products" p ON p."ProductID" = d."ProductID" WHERE d."OrderID" = :order;
