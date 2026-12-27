-- The keys of the copied tables (the schemas as loaded have the same keys; fact_order_line has none).
ALTER TABLE {company}."Orders" ADD PRIMARY KEY ("OrderID");
ALTER TABLE {company}."Order Details" ADD PRIMARY KEY ("OrderID", "ProductID");
ALTER TABLE {company}."Customers" ADD PRIMARY KEY ("CustomerID");
ALTER TABLE {dw}.fact_order ADD PRIMARY KEY (order_id);
ALTER TABLE {dw}.fact_sales_target ADD PRIMARY KEY (category_key, month_date_key);
ALTER TABLE {dw}.dim_customer ADD PRIMARY KEY (customer_key);
ALTER TABLE {dw}.dim_product ADD PRIMARY KEY (product_key);
ALTER TABLE {dw}.dim_category ADD PRIMARY KEY (category_key);
ALTER TABLE {dw}.dim_date ADD PRIMARY KEY (date_key);
