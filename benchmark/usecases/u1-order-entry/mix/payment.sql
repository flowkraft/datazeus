-- A customer pays an invoice in full by card, in one transaction: the payment, the invoice marked paid, and its ledger
-- entry (cash in, receivables down).
-- param payment = seq(bench.Payments.PaymentID)
-- param entry = seq(bench.LedgerEntries.EntryID)
-- param invoice = key(company.Invoices.InvoiceID)
INSERT INTO {bench}."Payments" ("PaymentID", "InvoiceID", "OrderID", "CustomerID", "Kind", "Method", "PaymentDate", "Amount")
SELECT :payment, i."InvoiceID", i."OrderID", o."CustomerID", 'Payment', 'Card', CURRENT_DATE, i."Amount"
FROM {company}."Invoices" i JOIN {company}."Orders" o ON o."OrderID" = i."OrderID"
WHERE i."InvoiceID" = :invoice;
UPDATE {company}."Invoices" SET "PaidDate" = CURRENT_DATE WHERE "InvoiceID" = :invoice;
INSERT INTO {bench}."LedgerEntries" ("EntryID", "EntryDate", "SourceType", "SourceID") VALUES (:entry, CURRENT_DATE, 'Payment', :payment);
INSERT INTO {bench}."LedgerLines" ("EntryID", "LineNo", "AccountID", "Debit", "Credit")
SELECT :entry, 1, 1000, y."Amount", 0 FROM {bench}."Payments" y WHERE y."PaymentID" = :payment
UNION ALL SELECT :entry, 2, 1100, 0, y."Amount" FROM {bench}."Payments" y WHERE y."PaymentID" = :payment;
