-- A courier confirms a delivery: the order is marked shipped (keeping its first ship date) and the confirmation
-- recorded. A cancelled order stays cancelled and gets no confirmation.
-- param order = key(company.Orders.OrderID)
-- param confirmation = seq(company.CourierConfirmations.ConfirmationID)
UPDATE {company}."Orders"
SET "Status" = 'Shipped', "ShippedDate" = COALESCE("ShippedDate", CURRENT_TIMESTAMP), "UpdatedAt" = CURRENT_TIMESTAMP
WHERE "OrderID" = :order AND "Status" <> 'Cancelled';
INSERT INTO {company}."CourierConfirmations" ("ConfirmationID", "ShipperID", "OrderID", "DeliveredDate", "ReceivedDate")
SELECT :confirmation, o."ShipVia", o."OrderID", CURRENT_DATE, CURRENT_DATE FROM {company}."Orders" o
WHERE o."OrderID" = :order AND o."Status" = 'Shipped';
