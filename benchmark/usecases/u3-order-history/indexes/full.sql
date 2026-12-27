-- The keys, and an index for each look-up by something else: a customer's orders by date, a product's order lines.
ALTER TABLE {company}."Orders" ADD PRIMARY KEY ("OrderID");
ALTER TABLE {company}."Order Details" ADD PRIMARY KEY ("OrderID", "ProductID");
ALTER TABLE {company}."Products" ADD PRIMARY KEY ("ProductID");
CREATE INDEX u3_orders_customer_date ON {company}."Orders" ("CustomerID", "OrderDate");
CREATE INDEX u3_order_details_product ON {company}."Order Details" ("ProductID");
