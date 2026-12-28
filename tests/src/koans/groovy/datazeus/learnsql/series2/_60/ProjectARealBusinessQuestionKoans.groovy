package datazeus.learnsql.series2._60

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 60   THE PROJECT                     ║
 * ║                       A Real Business Case, End to End                   ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the step: you WRITE THE QUERY.
 * Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _60  (Windows)   ./zeus.sh koans learnsql series2 _60  (macOS/Linux)
 *
 * KOANS 4 AND 8 ARE PREDICTIONS: the queries are written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 * KOANS 10 AND 11 ARE THE WHOLE QUERY: the comment asks the question, and you write all of the
 * SQL, from the steps you wrote above.
 * Nothing here writes: every koan is a SELECT, koan 8's look at the lesson's fix included.
 *
 * If it comes back wrong, the hint shows what your query returned next to what it should.
 * Read the difference: it usually names the mistake. Fix the SQL, not the numbers.
 *
 * ── THE QUESTION: THE SAME CASE, FROM THE SUPPLIER SIDE ─────────────────────
 *
 * The lesson followed the money from the orders to the courier. Here you follow it to the
 * SUPPLIERS: whose goods sit in the orders that were shipped and never invoiced, how much, and
 * is any supplier the cause? Same orders, other tables: "Order Details", "Products" and
 * "Suppliers", and "CourierConfirmations" for the courier's word.
 *
 * "Shipped, never invoiced", in every year, not only 2024 (the lesson's 178, and 10 older):
 *     "Orders"."Status" = 'Shipped', and no row in "Invoices" with the order's "OrderID".
 * Read "Status", not "ShippedDate": the ship date is what the outage lost, and the column the
 * lesson's fix fills in.
 *
 * The value of an order line, as in every lesson of the series:
 *     "UnitPrice" * "Quantity" * (1 - "Discount")
 *
 * ELEVEN KOANS, IN THE ORDER THE CASE IS SOLVED:
 *    1  one row per what? the orders and their lines
 *    2  a share, not a count: shipped and never invoiced
 *    3  the money, per supplier: the five largest
 *    4  predict: the orders, and their ship dates
 *    5  is any supplier the cause? the highest shares
 *    6  a window: each supplier's part of the whole
 *    7  the courier's word, per supplier: EXISTS, not a join
 *    8  predict: the fix, read before it runs
 *    9  ROLLUP: the money never invoiced, per year
 *   10  write the whole thing: the supplier report
 *   11  the habit: the joins kept every customer
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Orders" — 10,000 rows. "OrderID", "CustomerID", "OrderDate", "ShippedDate", "Status"
 *     ('Open', 'Shipped' or 'Cancelled').
 *   "Invoices" — 9,532 rows, one per invoiced order. "OrderID".
 *   "Order Details" — 25,233 rows, one per product on an order. "OrderID", "ProductID",
 *     "UnitPrice", "Quantity", "Discount".
 *   "Products" — 80 rows. "ProductID", "SupplierID".
 *   "Suppliers" — 20 rows. "SupplierID", "CompanyName".
 *   "CourierConfirmations" — 189 rows over 172 orders: some orders were confirmed twice or three
 *     times. "ConfirmationID", "OrderID", "DeliveredDate", "ReceivedDate".
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class ProjectARealBusinessQuestionKoans extends NorthwindCoKoanBase {

    // 1) ONE ROW PER WHAT? THE ORDERS AND THEIR LINES. Decide the grain before anything else.
    //    The query below keeps the shipped orders that were never invoiced and joins their lines.
    //    After the join there is one row per LINE, so COUNT(*) counts the lines. Fill in the
    //    count of the ORDERS: each order once, however many lines it has.
    //    (188 orders, 460 lines.)
    def "one row per what? the orders and their lines"() {
        expect:
        shouldReturn([[188, 460]], '''
            SELECT ___ AS "Orders", COUNT(*) AS "Lines"
            FROM "Orders" o
            JOIN "Order Details" d ON d."OrderID" = o."OrderID"
            WHERE o."Status" = 'Shipped'
              AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
        ''')
    }

    // 2) A SHARE, NOT A COUNT. Of all the SHIPPED orders, what share was never invoiced? The two
    //    counts are written for you. Fill in what goes inside the ROUND: the never-invoiced
    //    orders as a percentage of the shipped ones (1.25 means 1.25 %).
    //    CAREFUL: two counts are two whole numbers, and a whole number divided by a bigger one
    //    is 0 on PostgreSQL, and here too, where the koans run DuckDB the PostgreSQL way. Make
    //    one side a decimal first: 100.0 * …
    //    CAREFUL: "Never invoiced" and "Shipped" are names made in this same SELECT. DuckDB lets
    //    you use them here, so that passes, and PostgreSQL says they do not exist: write the two
    //    counts out again.
    //    (9,720 orders were shipped; 188 of them were never invoiced.)
    def "a share, not a count: shipped and never invoiced"() {
        expect:
        shouldReturn([[188, 9720, 1.93]], '''
            SELECT SUM(CASE WHEN NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
                            THEN 1 ELSE 0 END) AS "Never invoiced",
                   COUNT(*) AS "Shipped",
                   ROUND(___, 2) AS "Never invoiced %"
            FROM "Orders" o
            WHERE o."Status" = 'Shipped'
        ''')
    }

    // 3) THE MONEY, PER SUPPLIER: THE FIVE LARGEST. Whose goods sit in those 188 orders? The WITH
    //    keeps them, and "Order Details" holds their lines. A line names its product, and
    //    "Products"."SupplierID" says whose goods it is. Fill in the two joins that take each
    //    line to its supplier, as p and s: the SELECT and the GROUP BY read them.
    //    (Baltic Producers is first, with 32,059.16; all 20 suppliers have goods in those
    //    orders.)
    def "the money, per supplier: the five largest"() {
        expect:
        shouldReturn([["Baltic Producers", 32059.16], ["Bramble Dairy", 31621.51], ["Saffron Farms", 30364.53],
                      ["Harbor Brewery", 25767.17], ["Nordic Fisheries", 25025.94]], '''
            WITH never_invoiced AS (
              SELECT o."OrderID"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            )
            SELECT s."CompanyName", ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Value"
            FROM never_invoiced n
            JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            ___
            GROUP BY s."SupplierID", s."CompanyName"
            ORDER BY "Value" DESC
            LIMIT 5
        ''')
    }

    // 4) PREDICT: THE ORDERS, AND THEIR SHIP DATES. The lesson's trap: ask for a ship date and
    //    no invoice, and you get zero. COUNT(*) counts rows; COUNT of a column counts only the
    //    rows where that column is not NULL. The query below counts koan 1's orders both ways.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · what does COUNT(*) return?
    //      · and COUNT(o."ShippedDate")?
    def "predict: the orders, and their ship dates"() {
        given: "the shipped, never-invoiced orders, counted two ways"
        def r = rows('''
            SELECT COUNT(*), COUNT(o."ShippedDate")
            FROM "Orders" o
            WHERE o."Status" = 'Shipped'
              AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
        ''')[0]

        expect:
        r[0] == ___
        r[1] == ___
    }

    // 5) IS ANY SUPPLIER THE CAUSE? THE HIGHEST SHARES. A total favours the big suppliers; a share
    //    does not. For each supplier: the value of its goods in the shipped orders that were
    //    never invoiced, as a percentage of the value of its goods in ALL its shipped orders. The
    //    first WITH marks each shipped order: never is 1 when it has no invoice. Fill in the
    //    share: a CASE inside the SUM keeps only the never-invoiced lines, and the SUM of every
    //    line is what it is a share of.
    //    (The highest is Quayside Kitchens, 2.7 %; the lowest, Dune Orchards, 0.3 %. Every
    //    supplier lost a little and none a lot: the cause is not on the supplier side.)
    def "is any supplier the cause? the highest shares"() {
        expect:
        shouldReturn([["Quayside Kitchens", 2.7], ["Meadow Dairy", 2.6], ["Bramble Dairy", 2.5]], '''
            WITH shipped AS (
              SELECT o."OrderID",
                     CASE WHEN EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
                          THEN 0 ELSE 1 END AS never
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
            ), shares AS (
              SELECT s."CompanyName", ___ AS share
              FROM shipped n
              JOIN "Order Details" d ON d."OrderID" = n."OrderID"
              JOIN "Products" p ON p."ProductID" = d."ProductID"
              JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
              GROUP BY s."SupplierID", s."CompanyName"
            )
            SELECT "CompanyName", ROUND(share, 1) AS "Share %"
            FROM shares
            ORDER BY share DESC
            LIMIT 3
        ''')
    }

    // 6) A WINDOW: EACH SUPPLIER'S PART OF THE WHOLE. Koan 3's five, with one more column: the
    //    supplier's value as a percentage of ALL the never-invoiced value, every supplier's
    //    together. The WITH gives one row per supplier, with its value v. Fill in the divisor,
    //    with a window: the total of v over all 20 suppliers, which every row must see.
    //    (Baltic Producers holds 11.6 %.)
    def "a window: each supplier's part of the whole"() {
        expect:
        shouldReturn([["Baltic Producers", 32059.16, 11.6], ["Bramble Dairy", 31621.51, 11.5],
                      ["Saffron Farms", 30364.53, 11.0], ["Harbor Brewery", 25767.17, 9.3],
                      ["Nordic Fisheries", 25025.94, 9.1]], '''
            WITH never_invoiced AS (
              SELECT o."OrderID"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            ), per_supplier AS (
              SELECT s."CompanyName", SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS v
              FROM never_invoiced n
              JOIN "Order Details" d ON d."OrderID" = n."OrderID"
              JOIN "Products" p ON p."ProductID" = d."ProductID"
              JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
              GROUP BY s."SupplierID", s."CompanyName"
            )
            SELECT "CompanyName", ROUND(v, 2) AS "Value", ROUND(100 * v / ___, 1) AS "Of all %"
            FROM per_supplier
            ORDER BY v DESC
            LIMIT 5
        ''')
    }

    // 7) THE COURIER'S WORD, PER SUPPLIER: EXISTS, NOT A JOIN. Of each supplier's goods in the
    //    never-invoiced orders, how much sits in orders the courier CONFIRMED, orders with a row
    //    in "CourierConfirmations"? This is koan 3's query with a WHERE. Fill in the WHERE.
    //    CAREFUL: some orders were confirmed twice or three times. JOIN "CourierConfirmations"
    //    and those orders' lines are counted twice or three times: Harbor Brewery would come
    //    first, with 31,448.17, more than the 25,767.17 it has in those orders. Ask whether a
    //    confirmation EXISTS.
    //    (Bramble Dairy is first now, with 26,914.81: Baltic Producers has more goods in those
    //    orders, but less of it confirmed.)
    def "the courier's word, per supplier: EXISTS, not a join"() {
        expect:
        shouldReturn([["Bramble Dairy", 26914.81], ["Baltic Producers", 26651.43], ["Saffron Farms", 26183.83]], '''
            WITH never_invoiced AS (
              SELECT o."OrderID"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            )
            SELECT s."CompanyName", ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Confirmed"
            FROM never_invoiced n
            JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            JOIN "Products" p ON p."ProductID" = d."ProductID"
            JOIN "Suppliers" s ON s."SupplierID" = p."SupplierID"
            WHERE ___
            GROUP BY s."SupplierID", s."CompanyName"
            ORDER BY "Confirmed" DESC
            LIMIT 3
        ''')
    }

    // 8) PREDICT: THE FIX, READ BEFORE IT RUNS. The lesson's fix is one transaction in two
    //    parts. Part 1 gives each confirmed order with no ship date the "DeliveredDate" of its
    //    first confirmation. Part 2 then inserts an invoice for every order that HAS a ship date
    //    and no invoice. Here both parts are only read, as counts: nothing is written.
    //    The facts: 189 confirmations over 172 orders. Of those 172 orders, eight already have a
    //    ship date and an invoice; the others have neither.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows of one_per_order have rn = 1?
    //      · how many orders would part 1 give a ship date?
    //      · and if part 2 ran FIRST, before part 1, how many invoices would it insert?
    def "predict: the fix, read before it runs"() {
        given: "the fix's two parts, as counts"
        def r = rows('''
            WITH one_per_order AS (
              SELECT "OrderID", "DeliveredDate",
                     ROW_NUMBER() OVER (PARTITION BY "OrderID"
                                        ORDER BY "ReceivedDate", "ConfirmationID") AS rn
              FROM "CourierConfirmations"
            )
            SELECT (SELECT COUNT(*) FROM one_per_order WHERE rn = 1),
                   (SELECT COUNT(*) FROM one_per_order c
                    JOIN "Orders" o ON o."OrderID" = c."OrderID"
                    WHERE c.rn = 1 AND o."ShippedDate" IS NULL),
                   (SELECT COUNT(*) FROM "Orders" o
                    WHERE o."ShippedDate" IS NOT NULL
                      AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID"))
        ''')[0]

        expect:
        r[0] == ___
        r[1] == ___
        r[2] == ___
    }

    // 9) ROLLUP: THE MONEY NEVER INVOICED, PER YEAR, AND THE TOTAL. The lesson's closing table
    //    ended on a ROLLUP row. Here: the shipped orders that were never invoiced, per year of
    //    "OrderDate", and one more row for all the years together, where the year is NULL. Fill
    //    in the GROUP BY that adds that row.
    //    (Six rows: 2020 to 2024, then the total. 2024's row is the lesson's: 178 orders,
    //    257,319.65. The total row is koan 1's 188 orders.)
    def "ROLLUP: the money never invoiced, per year"() {
        expect:
        shouldReturn([[2020, 3, 5350.21], [2021, 2, 3015.92], [2022, 3, 7303.96], [2023, 2, 2708.70],
                      [2024, 178, 257319.65], [null, 188, 275698.44]], '''
            WITH never_invoiced AS (
              SELECT o."OrderID", o."OrderDate"
              FROM "Orders" o
              WHERE o."Status" = 'Shipped'
                AND NOT EXISTS (SELECT 1 FROM "Invoices" i WHERE i."OrderID" = o."OrderID")
            )
            SELECT EXTRACT(YEAR FROM n."OrderDate") AS "Year", COUNT(DISTINCT n."OrderID") AS "Orders",
                   ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS "Value"
            FROM never_invoiced n
            JOIN "Order Details" d ON d."OrderID" = n."OrderID"
            GROUP BY ___
            ORDER BY "Year" NULLS LAST
        ''')
    }

    // 10) The whole thing — no scaffolding.
    //    THE QUESTION: the supplier report. For the five suppliers with the most value in the
    //    shipped orders that were never invoiced:
    //      · columns: "CompanyName"; the number of those ORDERS that hold its goods; the value, to
    //        the cent; its percentage of all the never-invoiced value, to one decimal; the value in
    //        orders the courier confirmed, to the cent
    //      · five rows, the largest value first
    //    Every step is one you have written above. Name them with WITH, check each one's rows in
    //    CloudBeaver, then put them together.
    //    (Baltic Producers: 43 orders, 32,059.16, 11.6 %, 26,651.43 confirmed.)
    def "write the whole thing: the supplier report"() {
        expect:
        shouldReturn([["Baltic Producers", 43, 32059.16, 11.6, 26651.43],
                      ["Bramble Dairy", 44, 31621.51, 11.5, 26914.81],
                      ["Saffron Farms", 45, 30364.53, 11.0, 26183.83],
                      ["Harbor Brewery", 47, 25767.17, 9.3, 25119.66],
                      ["Nordic Fisheries", 40, 25025.94, 9.1, 22421.68]], '''
            ___
        ''')
    }

    // 11) The whole query again: THE HABIT, NOT THE QUERY. After every join, ask: did the number
    //    of the thing I am reporting on change? Here the joins to the lines make one row per LINE
    //    on purpose, so count the customers, DISTINCT, before the joins and after: if a join lost
    //    a customer, the second count is smaller.
    //    THE QUESTION: how many distinct customers placed the shipped, never-invoiced orders?
    //      · counted on "Orders" alone, and counted again after the joins to "Order Details",
    //        "Products" and "Suppliers"
    //      · one row, two columns: the count before the joins, then the count after
    //    (They agree, 51 and 51: these joins lost no customer. A count of the rows after the joins
    //    would not tell you that: there are 460, one per line.)
    def "the habit: the joins kept every customer"() {
        expect:
        shouldReturn([[51, 51]], '''
            ___
        ''')
    }
}
