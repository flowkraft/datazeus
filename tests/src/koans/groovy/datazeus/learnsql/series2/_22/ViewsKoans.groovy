package datazeus.learnsql.series2._22

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 22   VIEWs, CREATE TABLE AS          ║
 * ║                                          & Temp Tables                   ║
 * ║                                          Save the Query, or Its Answer   ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _22  (Windows)   ./zeus.sh koans learnsql series2 _22  (macOS/Linux)
 *
 * KOAN 3 IS A PREDICTION: the queries are written for you, and each `___` is your answer.
 * Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * KOAN 5 IS AN EQUIVALENCE KOAN. It runs a nested query first — one you are given, already
 * correct — and then checks that the view YOU write, read the same way, returns exactly the
 * same rows. A view is only that query saved if the answer did not move.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     CREATE VIEW name AS SELECT …;          <- saves the QUERY; every read runs it again
 *     SELECT … FROM name WHERE …;            <- read it like a table; the filter goes here
 *
 *     CREATE TABLE name AS SELECT …;         <- saves the ANSWER, as it is right now
 *     CREATE TEMP TABLE name AS SELECT …;    <- the same, gone when you disconnect
 *
 *     CREATE OR REPLACE VIEW name AS SELECT …;   <- change a view: new columns go at the end
 *
 *   1. A VIEW SAVES THE QUERY, NOT THE ROWS. It takes no parameters: put WHERE on the read.
 *   2. ONE ROW PER WHAT? Count a view against what it is about before you add anything up
 *      from it. A view that joined more detailed rows repeats a value once per detail row.
 *   3. A TABLE MADE WITH AS KEEPS THE ANSWER and does not change when the data does. A TEMP
 *      table is the same, for one session.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, in the same order, on DIFFERENT QUESTIONS. The lesson saves views over the
 * customers, the orders, their lines and their invoices. Here you save views and tables over
 * the products, their categories, their suppliers and their stock movements.
 *
 * TEN KOANS, EASIEST FIRST:
 *   1    save it, then read it: a view of the products still sold
 *   2    a view takes no parameters: the beverages, with WHERE
 *   3    predict: one row per what? count the stock-movements view
 *   4    one row per product: the stock and the movements, both right
 *   5    equivalent: the supplier query, saved as a view
 *   6    save the answer: today's products on sale, as a table
 *   7    a table for one session: stock value per category
 *   8    change a view: the new column goes at the end
 *   9    write the whole thing: a view of the categories, and its read
 *  10    write the whole thing: suppliers counted at their own grain
 *
 * EVERY RUN STARTS FROM A FRESH COPY of the database, so a view or table made in an earlier
 * run is never in the way, and the koans run in order on ONE connection: a view made in a
 * koan is there for the koans after it.
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. THERE, what
 * you create stays: create a name a second time and PostgreSQL says it already exists — DROP
 * VIEW or DROP TABLE it first. KEEP THE DOUBLE QUOTES on every column name, spelled as the
 * schema spells them: DuckDB forgives a wrong capital letter and PostgreSQL does not. The
 * names you create yourself (products_on_sale, …) are lower case and need no quotes.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Products" — 80 rows, one per product. "ProductID", "ProductName", "SupplierID",
 *     "CategoryID", "UnitPrice", "UnitCost", "UnitsInStock", "Discontinued" (true or false).
 *     74 are still sold ("Discontinued" false); every product has some units in stock.
 *   "Categories" — 8 rows. "CategoryID", "CategoryName".
 *   "Suppliers" — 20 rows, one per supplier. "SupplierID", "CompanyName", "Country".
 *     Every supplier supplies at least one product.
 *   "StockMovements" — 29264 rows, one per movement of stock in or out of the warehouse.
 *     "MovementID", "ProductID", "MovementDate", "MovementType" ('Receipt', 'Sale', 'Return'
 *     or 'Adjustment'), "Quantity". Every movement is of exactly one product.
 *   information_schema.tables — one row per table and view: "table_name", and "table_type",
 *     which says 'VIEW', 'BASE TABLE' or 'LOCAL TEMPORARY'.
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class ViewsKoans extends NorthwindCoKoanBase {

    // 1) SAVE IT, THEN READ IT. The query after AS picks the products still sold. Fill in the
    //    word that saves the QUERY under the name products_on_sale — not its rows. The second
    //    statement reads it like a table, and asks the database what kind of thing it saved.
    //    (One row: how many products, and the kind.)
    def "save it, then read it: a view of the products still sold"() {
        expect:
        shouldReturn([[74, "VIEW"]], '''
            CREATE ___ products_on_sale AS
            SELECT "ProductName", "UnitsInStock"
            FROM "Products"
            WHERE NOT "Discontinued";

            SELECT (SELECT COUNT(*) FROM products_on_sale) AS "Products",
                   (SELECT table_type FROM information_schema.tables
                    WHERE table_name = 'products_on_sale') AS "Kind"
        ''')
    }

    // 2) A VIEW TAKES NO PARAMETERS. product_catalog has every product with its category and
    //    price — one view for every question. There is no way to hand it a category; the
    //    question goes on the read. Fill in the condition that keeps the beverages.
    //    (Three rows, the dearest first. Ten beverages in all.)
    def "a view takes no parameters: the beverages, with WHERE"() {
        given: "one view for every category"
        db.execute('''
            CREATE VIEW product_catalog AS
            SELECT p."ProductName", c."CategoryName", p."UnitPrice"
            FROM "Products" p
            JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
        ''')

        expect:
        shouldReturn([["Alpine Ale", 39.10], ["Island Ale", 37.51], ["Highland Ale", 32.03]], '''
            SELECT "ProductName", "UnitPrice"
            FROM product_catalog
            WHERE ___
            ORDER BY "UnitPrice" DESC
            LIMIT 3
        ''')
    }

    // 3) PREDICT: ONE ROW PER WHAT? Somebody saved product_movements to answer questions about
    //    the warehouse: every stock movement, with the product's name and its "UnitsInStock"
    //    beside it. The queries are written for you; the predictions are yours. The facts you
    //    need are in the schema at the top: 80 products, 29264 stock movements, every movement
    //    of exactly one product. Summed over "Products", the units in stock come to 5015.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the view have?
    //      · does "UnitsInStock" summed over the view come to 5015 (true or false)?
    //    (A product's stock is on every one of its movements.)
    def "predict: one row per what? count the stock-movements view"() {
        given: "a view of the stock movements, each with its product"
        db.execute('''
            CREATE VIEW product_movements AS
            SELECT m."MovementID", m."MovementDate", m."MovementType", m."Quantity",
                   p."ProductID", p."ProductName", p."UnitsInStock"
            FROM "StockMovements" m
            JOIN "Products" p ON p."ProductID" = m."ProductID"
        ''')
        def viewRows = firstCell('SELECT COUNT(*) FROM product_movements')
        boolean sumIsTheStock = firstCell('SELECT SUM("UnitsInStock") FROM product_movements') == 5015

        expect:
        viewRows == ___
        sumIsTheStock == ___
    }

    // 4) ONE ROW PER PRODUCT. The warehouse wants the stock AND the number of movements, from
    //    one view it can sum safely. Fill in the query behind product_stock so that it has ONE
    //    ROW PER PRODUCT: its "ProductID", its "UnitsInStock", and its number of stock movements
    //    as "Movements". The read below counts the view, then sums both columns.
    //    (One row. Both sums must be the real ones: the stock you were told in koan 3, and every
    //     movement once.)
    def "one row per product: the stock and the movements, both right"() {
        expect:
        shouldReturn([[80, 5015, 29264]], '''
            CREATE VIEW product_stock AS
            ___;

            SELECT COUNT(*) AS "Products", SUM("UnitsInStock") AS "Stock",
                   SUM("Movements") AS "Movements"
            FROM product_stock
        ''')
    }

    // 5) EQUIVALENT: THE SUPPLIER QUERY, SAVED AS A VIEW. The nested query below is right: the
    //    suppliers whose stock is worth more than the average supplier's, valued at cost
    //    ("UnitsInStock" * "UnitCost"). Its brackets hold the same step twice. Save that step
    //    as the view supplier_stock — one row per "SupplierID", with its number of products as
    //    "Products" and its stock value as "Stock value" — so that the read below returns
    //    EXACTLY the rows the nested one does.
    //    (Seven suppliers.)
    def "equivalent: the supplier query, saved as a view"() {
        given: "the nested version, which is correct"
        def nested = rows('''
            SELECT s."CompanyName", t."Products", ROUND(t."Stock value", 2) AS "Stock value"
            FROM (SELECT "SupplierID", COUNT(*) AS "Products",
                         SUM("UnitsInStock" * "UnitCost") AS "Stock value"
                  FROM "Products"
                  GROUP BY "SupplierID") AS t
            JOIN "Suppliers" s ON s."SupplierID" = t."SupplierID"
            WHERE t."Stock value" > (SELECT AVG(t2."Stock value")
                                     FROM (SELECT "SupplierID", SUM("UnitsInStock" * "UnitCost") AS "Stock value"
                                           FROM "Products"
                                           GROUP BY "SupplierID") AS t2)
            ORDER BY t."Stock value" DESC
        ''')

        expect: "your view, read the same way, returns the same rows"
        shouldReturn(nested, '''
            CREATE VIEW supplier_stock AS
            ___;

            SELECT s."CompanyName", v."Products", ROUND(v."Stock value", 2) AS "Stock value"
            FROM supplier_stock v
            JOIN "Suppliers" s ON s."SupplierID" = v."SupplierID"
            WHERE v."Stock value" > (SELECT AVG("Stock value") FROM supplier_stock)
            ORDER BY v."Stock value" DESC
        ''')
    }

    // 6) SAVE THE ANSWER. products_on_sale, the view from koan 1, runs again on every read.
    //    Keep today's answer instead: write the ONE statement that saves its rows as a TABLE
    //    called on_sale_today. The read below counts both and asks what kind on_sale_today is.
    //    (Today they agree. When a product stops being sold, the view follows and the table
    //     does not.)
    def "save the answer: today's products on sale, as a table"() {
        expect:
        shouldReturn([[74, 74, "BASE TABLE"]], '''
            ___;

            SELECT (SELECT COUNT(*) FROM products_on_sale) AS "View",
                   (SELECT COUNT(*) FROM on_sale_today) AS "Table",
                   (SELECT table_type FROM information_schema.tables
                    WHERE table_name = 'on_sale_today') AS "Kind"
        ''')
    }

    // 7) A TABLE FOR ONE SESSION. The buyer needs the stock value per category for an hour of
    //    questions, not forever. Write the ONE statement that saves it as a table that is gone
    //    when the connection closes, called category_stock: one row per "CategoryName", with the
    //    stock valued at cost ("UnitsInStock" * "UnitCost") summed as "Stock value". The read
    //    below shows the three biggest, and what kind category_stock is.
    //    (Koan 6's statement, with one more word, and a GROUP BY behind its AS.)
    def "a table for one session: stock value per category"() {
        expect:
        shouldReturn([["Meat/Poultry", 16386.49, "LOCAL TEMPORARY"], ["Condiments", 12956.61, "LOCAL TEMPORARY"],
                      ["Dairy Products", 12480.87, "LOCAL TEMPORARY"]], '''
            ___;

            SELECT "CategoryName", ROUND("Stock value", 2) AS "Stock value",
                   (SELECT table_type FROM information_schema.tables
                    WHERE table_name = 'category_stock') AS "Kind"
            FROM category_stock
            ORDER BY "Stock value" DESC
            LIMIT 3
        ''')
    }

    // 8) CHANGE A VIEW: THE NEW COLUMN GOES AT THE END. supplier_products has two columns:
    //    "CompanyName" and "Products", its number of products. Replace it with a version that
    //    keeps those two, in that order, and adds the units in stock as "Units" AT THE END.
    //    PostgreSQL refuses anything else — a renamed, dropped or moved column — and DuckDB
    //    would let it through, so the read below checks the order of the columns.
    //    (Three rows: name, products, units.)
    def "change a view: the new column goes at the end"() {
        given: "the view as it is today"
        db.execute('''
            CREATE VIEW supplier_products AS
            SELECT s."CompanyName", COUNT(*) AS "Products"
            FROM "Suppliers" s
            JOIN "Products" p ON p."SupplierID" = s."SupplierID"
            GROUP BY s."CompanyName"
        ''')

        expect:
        shouldReturn([["Baltic Producers", 7, 495], ["Bramble Producers", 7, 496], ["Harbor Brewery", 6, 422]], '''
            CREATE OR REPLACE VIEW supplier_products AS
            ___;

            SELECT *
            FROM supplier_products
            ORDER BY "Products" DESC, "CompanyName"
            LIMIT 3
        ''')
    }

    // 9) The whole thing — no scaffolding. Two statements.
    //    THE QUESTION: which categories have an average price above 25, over the products
    //    still sold?
    //      · first save a view called category_prices with one row per "CategoryName": the
    //        category, its number of products still sold as "Products", and their average
    //        "UnitPrice" ROUNDed to 2 decimals as "Average price"
    //      · then read the view: every column, only the categories whose average price is
    //        above 25, the dearest first
    //    (The filter goes on the read, as in koan 2. Eight categories in all.)
    def "write the whole thing: a view of the categories, and its read"() {
        expect:
        shouldReturn([["Meat/Poultry", 9, 39.98], ["Confections", 10, 29.29], ["Dairy Products", 9, 28.20]], '''
            ___
        ''')
    }

    // 10) The whole thing again.
    //     THE QUESTION: in the countries with more than one supplier, how many suppliers, how
    //     many products and how many units in stock?
    //       · first a TEMP table called supplier_units with ONE ROW PER SUPPLIER: its
    //         "SupplierID", its number of products as "Products", its units in stock as "Units"
    //       · then join it to "Suppliers" and return one row per "Country": the country, the
    //         suppliers as "Suppliers", the products summed as "Products", the units summed
    //         as "Units" — only the countries with more than one supplier, most units first
    //     Count the suppliers after joining the products and you count products: Switzerland
    //     would show 11 suppliers. The temp table keeps one row per supplier (koan 4).
    //     (Four rows. Fourteen countries have a supplier.)
    def "write the whole thing: suppliers counted at their own grain"() {
        expect:
        shouldReturn([["Switzerland", 3, 11, 732], ["Norway", 2, 7, 549], ["USA", 2, 9, 473], ["Italy", 3, 10, 433]], '''
            ___
        ''')
    }
}
