package datazeus.learnsql.series2._58

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 58   MEDIAN & PERCENTILES            ║
 * ║                       WITHIN GROUP, and Why AVG Is Not the Answer        ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _58  (Windows)   ./zeus.sh koans learnsql series2 _58  (macOS/Linux)
 *
 * KOANS 2, 4 AND 6 ARE PREDICTIONS: the queries are written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 * Nothing here writes: every koan is a SELECT.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     SELECT PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY col)   <- the median, as a measure
 *     SELECT PERCENTILE_DISC(0.5) WITHIN GROUP (ORDER BY col)   <- the median, a value from the data
 *     SELECT PERCENTILE_CONT(0.9) WITHIN GROUP (ORDER BY col)   <- the p90
 *     SELECT NTILE(4) OVER (ORDER BY col)                       <- a bucket number per ROW
 *
 *   1. TYPICAL MEANS THE MEDIAN, NOT THE AVERAGE. A few large values pull the average up; the
 *      median is the middle row's value, and they do not move it.
 *   2. DISC FOR A VALUE THAT EXISTS, CONT FOR A MEASURE. Over an even number of rows there is
 *      no single middle row: DISC returns the first of the two, CONT goes between them.
 *   3. A PERCENTILE SKIPS NULLS. It reads only the rows that have a value: say what it counted.
 *   4. NTILE BUCKETS ROWS; A PERCENTILE RETURNS A VALUE.
 *
 * PERCENTILE_CONT gives a DOUBLE on PostgreSQL, and ROUND(double, 2) is refused there: write
 * ROUND(CAST(PERCENTILE_CONT(…) WITHIN GROUP (…) AS NUMERIC), 2), as the lesson does.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, on OTHER COLUMNS. The lesson reads customers' totals,
 * order values, the dairy prices and the days to ship. Here you read the quantity on each
 * order line, the confections' and the condiments' prices, the freight, the ship region, all
 * 80 products, and the couriers.
 *
 * TEN KOANS, EASIEST FIRST:
 *   1    WITHIN GROUP: the median order line
 *   2    predict: DISC and CONT, ten confections
 *   3    a median per category: the order lines
 *   4    predict: one value, or every row
 *   5    a percentile: freight's p90
 *   6    predict: a median over NULLs
 *   7    NTILE: the products in four quartiles
 *   8    the median by hand: the condiments
 *   9    STDDEV: the confections' spread, two ways
 *   10   write the whole thing: freight per courier, median and p90
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Order Details" — 25,233 rows, one per product on an order. "OrderID", "ProductID",
 *     "UnitPrice", "Quantity" (units, a whole number), "Discount".
 *   "Orders" — 10,000 rows. "OrderID", "ShipVia" (the courier: "Shippers"."ShipperID"),
 *     "Freight" (to the cent), "ShipRegion" (a state or a province; NULL for most orders).
 *   "Products" — 80 rows. "ProductID", "ProductName", "CategoryID", "UnitPrice" (to the cent).
 *   "Categories" — 8 rows, 10 products each. "CategoryID" (2 'Condiments', 3 'Confections'), "CategoryName".
 *   "Shippers" — 4 rows, the couriers. "ShipperID" (1 to 4), "CompanyName".
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class MedianAndPercentilesKoans extends NorthwindCoKoanBase {

    // 1) WITHIN GROUP: THE MEDIAN ORDER LINE. 25,233 order lines; their average "Quantity" is
    //    37.85. The median is an ORDERED-SET aggregate: it needs the rows in order, and the
    //    ORDER BY goes inside it, after WITHIN GROUP. Finish it.
    //    (28: at least half the lines are for 28 units or fewer.)
    def "WITHIN GROUP: the median order line"() {
        expect:
        shouldReturn(28, '''
            SELECT PERCENTILE_DISC(0.5) ___ AS "Median quantity"
            FROM "Order Details"
        ''')
    }

    // 2) PREDICT: DISC AND CONT, TEN CONFECTIONS. Category 3's ten prices, in order:
    //      7.86  8.41  15.50  17.57  20.20  31.92  41.48  49.17  50.02  50.73
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · what does PERCENTILE_DISC(0.5) return?
    //      · and PERCENTILE_CONT(0.5), rounded to the cent?
    def "predict: DISC and CONT, ten confections"() {
        given: "the same ten prices, read two ways"
        def r = rows('''
            SELECT PERCENTILE_DISC(0.5) WITHIN GROUP (ORDER BY "UnitPrice"),
                   ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "UnitPrice") AS NUMERIC), 2)
            FROM "Products"
            WHERE "CategoryID" = 3
        ''')[0]

        expect:
        r[0] == ___
        r[1] == ___
    }

    // 3) A MEDIAN PER CATEGORY: THE ORDER LINES. The median "Quantity" of each category's order
    //    lines: one row per category, like any aggregate with GROUP BY. Write the median, as in
    //    koan 1, over d."Quantity".
    //    (Eight rows. Grains/Cereals' lines are the largest, a median of 65; Meat/Poultry's the
    //    smallest, 17.)
    def "a median per category: the order lines"() {
        expect:
        shouldReturn([["Beverages", 34], ["Condiments", 28], ["Confections", 24], ["Dairy Products", 39],
                      ["Grains/Cereals", 65], ["Meat/Poultry", 17], ["Produce", 30], ["Seafood", 26]], '''
            SELECT c."CategoryName", ___ AS "Median quantity"
            FROM "Order Details" d
            JOIN "Products" p ON p."ProductID" = d."ProductID"
            JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
            GROUP BY c."CategoryName"
            ORDER BY c."CategoryName"
        ''')
    }

    // 4) PREDICT: ONE VALUE, OR EVERY ROW. The ten confections again, read by a median and by
    //    NTILE. Each query below wraps one of them and counts the rows it returns.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the median, WITHIN GROUP, return?
    //      · and NTILE(4), with OVER?
    def "predict: one value, or every row"() {
        given: "the same ten prices, WITHIN GROUP and OVER"
        def median = rows('''
            SELECT COUNT(*) FROM (
              SELECT PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "UnitPrice") AS "Median"
              FROM "Products"
              WHERE "CategoryID" = 3
            ) q
        ''')[0]
        def quartiles = rows('''
            SELECT COUNT(*) FROM (
              SELECT "ProductName", NTILE(4) OVER (ORDER BY "UnitPrice", "ProductID") AS "Quartile"
              FROM "Products"
              WHERE "CategoryID" = 3
            ) q
        ''')[0]

        expect:
        median[0] == ___
        quartiles[0] == ___
    }

    // 5) A PERCENTILE: FREIGHT'S p90. The median is the 0.5 percentile. The p90 is the 0.9: the
    //    freight that 90 orders in 100 stay at or under. Write it as the median beside it is
    //    written: PERCENTILE_CONT, rounded to the cent.
    //    CAREFUL: DuckDB takes ROUND(PERCENTILE_CONT(…), 2) without the CAST, so it passes here, and
    //    PostgreSQL refuses it (its PERCENTILE_CONT gives a DOUBLE). Keep the CAST: it runs in CloudBeaver too.
    //    (46.77 and 122.69.)
    def "a percentile: freight's p90"() {
        expect:
        shouldReturn([[46.77, 122.69]], '''
            SELECT ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "Freight") AS NUMERIC), 2) AS "Median",
                   ___ AS "p90"
            FROM "Orders"
        ''')
    }

    // 6) PREDICT: A MEDIAN OVER NULLS. Of the 10,000 orders, 2,577 have a "ShipRegion"; the
    //    others' is NULL. The median freight of those 2,577 on their own (WHERE "ShipRegion" IS
    //    NOT NULL) is 45.16. The query below has no WHERE: its CASE gives the freight of an order
    //    WITH a region, and NULL for every other order.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does COUNT(*) count?
    //      · what does the median return, rounded to the cent?
    def "predict: a median over NULLs"() {
        given: "a median over a CASE that is NULL for most orders"
        def r = rows('''
            SELECT COUNT(*),
                   ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (
                     ORDER BY CASE WHEN "ShipRegion" IS NOT NULL THEN "Freight" END) AS NUMERIC), 2)
            FROM "Orders"
        ''')[0]

        expect:
        r[0] == ___
        r[1] == ___
    }

    // 7) NTILE: THE PRODUCTS IN FOUR QUARTILES. NTILE(4) deals the rows, in order, into four
    //    buckets of (nearly) the same size: it counts ROWS, it does not read the values. Fill in
    //    the window that numbers each of the 80 products 1 to 4 by "UnitPrice", cheapest first.
    //    Two equal prices can sit on either side of a bucket's end: break ties by "ProductID", as
    //    the lesson does, so every engine deals them the same way.
    //    (Four rows of 20: 6.40 to 11.44, 11.73 to 18.76, 19.00 to 35.51, 36.30 to 81.00.)
    def "NTILE: the products in four quartiles"() {
        expect:
        shouldReturn([[1, 20, 6.40, 11.44], [2, 20, 11.73, 18.76], [3, 20, 19.00, 35.51], [4, 20, 36.30, 81.00]], '''
            SELECT "Quartile", COUNT(*) AS "Products", MIN("UnitPrice") AS "From", MAX("UnitPrice") AS "To"
            FROM (SELECT "UnitPrice", ___ AS "Quartile"
                  FROM "Products") q
            GROUP BY "Quartile"
            ORDER BY "Quartile"
        ''')
    }

    // 8) THE MEDIAN BY HAND: THE CONDIMENTS. With no percentile function: number the rows with
    //    ROW_NUMBER, count them with COUNT(*) OVER (), keep the middle row (an odd count) or the
    //    two middle rows (an even one), and average what you kept. Category 2 has ten products:
    //    rows 5 and 6. Write the WHERE so it keeps them for any count, odd or even.
    //    CAREFUL: n is a whole number, and so is 2. PostgreSQL drops the fraction: (n + 1) / 2 is 5.
    //    DuckDB, as the lesson runs it, keeps it: 5.5, there is no row 5.5, and that form keeps one row.
    //    These koans run DuckDB the PostgreSQL way (whole-number division on, so CloudBeaver agrees), so
    //    that form passes here too. Write one that is right on both, as the lesson does.
    //    (2 rows, 19.39: PERCENTILE_CONT's answer.)
    def "the median by hand: the condiments"() {
        expect:
        shouldReturn([[2, 19.39]], '''
            WITH d AS (
              SELECT "UnitPrice",
                     ROW_NUMBER() OVER (ORDER BY "UnitPrice", "ProductID") AS rn,
                     COUNT(*) OVER () AS n
              FROM "Products"
              WHERE "CategoryID" = 2
            )
            SELECT COUNT(*) AS "Rows", ROUND(CAST(AVG("UnitPrice") AS NUMERIC), 2) AS "Median"
            FROM d
            WHERE ___
        ''')
    }

    // 9) STDDEV: THE CONFECTIONS' SPREAD, TWO WAYS. STDDEV is a short name, not standard SQL. The
    //    standard has two names for the standard deviation, and the engines read STDDEV as different
    //    ones. Write both, by their standard names, over "UnitPrice": first the one PostgreSQL and
    //    DuckDB read STDDEV as, then the one MySQL reads it as.
    //    (On ten values the two land further apart than on 10,000 orders: 17.47 and 16.57.)
    def "STDDEV: the confections' spread, two ways"() {
        expect:
        shouldReturn([[29.29, 17.47, 16.57]], '''
            SELECT ROUND(AVG("UnitPrice"), 2) AS "Average",
                   ROUND(___, 2) AS "STDDEV on PostgreSQL",
                   ROUND(___, 2) AS "STDDEV on MySQL"
            FROM "Products"
            WHERE "CategoryID" = 3
        ''')
    }

    // 10) The whole thing — no scaffolding.
    //    THE QUESTION: for each courier, the median freight and the p90 freight of its orders.
    //      · columns: the courier's "CompanyName", then "Median", then "p90"
    //      · both with PERCENTILE_CONT, rounded to the cent (CAST … AS NUMERIC, as in koan 5)
    //      · one row per courier, in "ShipperID" order ("Orders"."ShipVia" is the courier)
    //    (Four rows; Speedy Express: 46.88 and 121.96.)
    def "write the whole thing: freight per courier, median and p90"() {
        expect:
        shouldReturn([["Speedy Express", 46.88, 121.96], ["United Package", 47.36, 129.24],
                      ["Federal Shipping", 46.84, 122.90], ["Northern Freight Lines", 44.27, 119.23]], '''
            ___
        ''')
    }
}
