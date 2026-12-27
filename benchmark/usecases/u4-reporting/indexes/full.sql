-- The keys, and the indexes the pairs are about: order dates (lesson 18), a customer's orders and a product's lines (lesson 22).
ALTER TABLE {company}."Orders" ADD PRIMARY KEY ("OrderID");
ALTER TABLE {company}."Order Details" ADD PRIMARY KEY ("OrderID", "ProductID");
ALTER TABLE {company}."Customers" ADD PRIMARY KEY ("CustomerID");
ALTER TABLE {dw}.fact_order ADD PRIMARY KEY (order_id);
ALTER TABLE {dw}.fact_sales_target ADD PRIMARY KEY (category_key, month_date_key);
ALTER TABLE {dw}.dim_customer ADD PRIMARY KEY (customer_key);
ALTER TABLE {dw}.dim_product ADD PRIMARY KEY (product_key);
ALTER TABLE {dw}.dim_category ADD PRIMARY KEY (category_key);
ALTER TABLE {dw}.dim_date ADD PRIMARY KEY (date_key);
CREATE INDEX u4_orders_date ON {company}."Orders" ("OrderDate");
CREATE INDEX u4_orders_customer ON {company}."Orders" ("CustomerID");
CREATE INDEX u4_order_details_product ON {company}."Order Details" ("ProductID");
