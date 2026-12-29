"""
Tier 3 dataset: Northwind Company at scale S as the files a data job receives, for Learn Python
Series 3 (files, databases, pandas, polars, DuckDB).

    python datasets/generated/make_northwind_co_s_files.py

WRITES datasets/generated/northwind_co_s/:
    customers.csv  products.csv  categories.csv  suppliers.csv  shippers.csv  employees.csv
    orders.csv  order_details.csv      the tables, one CSV each, with a header row
    orders.parquet  order_details.parquet   the same two big tables as Parquet, types kept
    web_orders.jsonl                   the web shop's order feed as it arrived: one JSON
                                       document per line, nested, and not all of them valid

WHY GENERATED AND NOT COMMITTED. It is 2.6 MB of CSV copied from a database DataZeus already
ships, and datasets/README.md says "Do not copy a Northwind table into a CSV". So the files are
derived, never stored: the only source is the committed northwind-co/northwind_co.duckdb, opened
READ-ONLY, and every figure a lesson quotes is the same one Learn SQL finds with a query.

WHY THE LEARNER DOES NOT EXPORT ANYTHING. They run this one command; nobody opens a database tool.

DETERMINISTIC: every row is written in key order, money as two decimals, one thread for Parquet,
so every learner gets the same bytes and a lesson's expected answer cannot drift.
"""

import os
import duckdb

HERE = os.path.dirname(os.path.abspath(__file__))
SOURCE = os.path.join(HERE, "..", "northwind-co", "northwind_co.duckdb")
OUT = os.path.join(HERE, "northwind_co_s")

# file name -> the query that writes it. Money is DECIMAL(19,4) in the database and discounts
# DECIMAL(8,4), and neither has more than two decimals in it (checked below), so the files carry
# two, as an invoice would.
TABLES = {
    "customers": 'SELECT * FROM Customers ORDER BY CustomerID',
    "products": 'SELECT * REPLACE (UnitPrice::DECIMAL(19,2) AS UnitPrice, UnitCost::DECIMAL(19,2) AS UnitCost) '
                'FROM Products ORDER BY ProductID',
    "categories": 'SELECT * FROM Categories ORDER BY CategoryID',
    "suppliers": 'SELECT * FROM Suppliers ORDER BY SupplierID',
    "shippers": 'SELECT * FROM Shippers ORDER BY ShipperID',
    "employees": 'SELECT * FROM Employees ORDER BY EmployeeID',
    "orders": 'SELECT * REPLACE (Freight::DECIMAL(19,2) AS Freight) FROM Orders ORDER BY OrderID',
    "order_details": 'SELECT * REPLACE (UnitPrice::DECIMAL(19,2) AS UnitPrice, Discount::DECIMAL(4,2) AS Discount) '
                     'FROM "Order Details" ORDER BY OrderID, ProductID',
}
PARQUET = ["orders", "order_details"]

# A cast to two decimals would round silently; refuse instead, the way academy-files-export.groovy does.
MONEY = [("Products", "UnitPrice"), ("Products", "UnitCost"), ("Orders", "Freight"), ('"Order Details"', "UnitPrice"),
         ('"Order Details"', "Discount")]


def main():
    os.makedirs(OUT, exist_ok=True)
    con = duckdb.connect(SOURCE, read_only=True)
    con.execute("SET search_path = 'northwind_co_s'")
    con.execute("SET threads = 1")
    for table, column in MONEY:
        n = con.execute(f"SELECT count(*) FROM {table} WHERE {column} <> round({column}, 2)").fetchone()[0]
        if n:
            raise SystemExit(f"{table}.{column}: {n} values have more than two decimals; the files would round them")

    for name, query in TABLES.items():
        path = os.path.join(OUT, name + ".csv")
        con.execute(f"COPY ({query}) TO '{path}' (HEADER, DELIMITER ',')")
        if name in PARQUET:
            con.execute(f"COPY ({query}) TO '{os.path.join(OUT, name + '.parquet')}' (FORMAT PARQUET)")

    # The feed exactly as the web shop sent it: Payload is the text received, one order per line.
    # Two payloads were cut short in transit and are not valid JSON; that is the data, not a bug.
    rows = con.execute("SELECT Payload FROM WebOrders ORDER BY WebOrderID").fetchall()
    with open(os.path.join(OUT, "web_orders.jsonl"), "w", encoding="utf-8", newline="\n") as f:
        for (payload,) in rows:
            f.write(payload.replace("\n", " ") + "\n")

    con.close()
    for name in sorted(os.listdir(OUT)):
        print(f"{os.path.getsize(os.path.join(OUT, name)):>10,}  {name}")


if __name__ == "__main__":
    main()
