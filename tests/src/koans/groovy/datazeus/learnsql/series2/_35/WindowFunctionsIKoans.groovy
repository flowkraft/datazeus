package datazeus.learnsql.series2._35

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 35   Window Functions I              ║
 * ║                                          OVER, PARTITION BY & ROW_NUMBER  ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _35  (Windows)   ./zeus.sh koans learnsql series2 _35  (macOS/Linux)
 *
 * KOANS 2, 5, 7 AND 9 ARE PREDICTIONS: the queries are written for you, and each `___` is
 * your answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     COUNT(*) OVER (PARTITION BY group_column)          <- the group's figure, on every row
 *
 *     WITH numbered AS (
 *       SELECT …, ROW_NUMBER() OVER (PARTITION BY group_column
 *                                    ORDER BY sort_column DESC, id DESC) AS rn   <- 1 = the latest
 *       FROM …
 *     )
 *     SELECT … FROM numbered WHERE rn = 1                <- filter OUTSIDE, in the outer query
 *
 *   1. A WINDOW FUNCTION KEEPS EVERY ROW and puts a figure beside it. GROUP BY folds the rows
 *      into one per group; OVER (PARTITION BY …) gives each row its group's figure. OVER ()
 *      with nothing inside makes the whole result one group.
 *   2. IT RUNS AFTER THE WHERE. The WHERE cannot see a window function, and a window function
 *      only sees the rows the WHERE kept. To filter on one, number in a WITH step and filter
 *      outside it.
 *   3. GIVE ROW_NUMBER AN ORDER BY THAT CANNOT TIE. When two rows tie on the sort key, which
 *      one gets number 1 is the engine's pick. Add a second key that is unique, like an ID.
 *   4. ROW_NUMBER, RANK AND DENSE_RANK DIFFER ONLY ON TIES: ROW_NUMBER numbers the tied rows
 *      apart, RANK gives them one place and skips the next, DENSE_RANK gives them one place and
 *      does not skip.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, in the same order, on DIFFERENT QUESTIONS. The lesson numbers customers'
 * orders and orders' status changes, and ranks customers by their orders. Here you count
 * suppliers per country, number each drink's price changes, rank the Dairy products by price,
 * share out each category's stock, look for the latest day of each product's stock
 * movements, and find the copies in a short list typed into the query.
 *
 * ELEVEN KOANS, EASIEST FIRST:
 *   1    window function: suppliers beside their country's count
 *   2    predict: GROUP BY or OVER
 *   3    ROW_NUMBER: the latest price change of each drink
 *   4    filter outside: the seafood above its category's average
 *   5    predict: where the WHERE goes
 *   6    a tie placed together, the next place skipped
 *   7    predict: the top two and the top three, three ways
 *   8    SUM OVER: each product's share of its category's stock
 *   9    predict: the latest day of each product's stock movements
 *  10    ROW_NUMBER: the copies in a stock count sent twice
 *  11    write the whole thing: each category's most expensive product
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not. (DuckDB also accepts a QUALIFY clause that
 * filters on a window function without the WITH step. PostgreSQL does not have it, so no koan
 * here needs it.)
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Suppliers" — 20 rows, one per supplier. "SupplierID", "CompanyName", "Country".
 *   "Categories" — 8 rows. "CategoryID", "CategoryName".
 *   "Products" — 80 rows, ten in each category. "ProductID", "ProductName", "CategoryID"
 *     (1 = Beverages, 4 = Dairy Products, 8 = Seafood), "UnitPrice", "UnitsInStock".
 *   "PriceChanges" — 255 rows, one per change of a product's price. "PriceChangeID",
 *     "ProductID", "ChangedDate", "OldPrice", "NewPrice". No product changed price twice on
 *     one day, and each product's latest change set the "UnitPrice" it has today.
 *   "StockMovements" — 29,264 rows, one per movement of stock in or out. "MovementID",
 *     "ProductID", "MovementDate" (a DATE: a product can move several times in one day),
 *     "MovementType", "Quantity".
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class WindowFunctionsIKoans extends NorthwindCoKoanBase {

    // 1) A WINDOW FUNCTION. Beside each supplier, how many suppliers are in its country? Every
    //    supplier stays a row of its own; the count is its country's. Fill in the OVER (…):
    //    which rows count together.
    //    (The six suppliers in the two busiest countries: Italy and Switzerland, three each.)
    def "window function: suppliers beside their country's count"() {
        expect:
        shouldReturn([["Alpine Kitchens", "Italy", 3], ["Delta Mills", "Italy", 3], ["Dune Orchards", "Italy", 3],
                      ["Bramble Producers", "Switzerland", 3], ["Kestrel Producers", "Switzerland", 3],
                      ["Quayside Kitchens", "Switzerland", 3]], '''
            SELECT "CompanyName", "Country", COUNT(*) OVER (___) AS "In country"
            FROM "Suppliers"
            ORDER BY "In country" DESC, "Country", "CompanyName"
            LIMIT 6
        ''')
    }

    // 2) PREDICT: GROUP BY OR OVER. The 80 products, ten in each of 8 categories, counted per
    //    category two ways.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the GROUP BY return?
    //      · how many rows does the window function return?
    //      · what number does the window function put beside Alpine Ale, a drink?
    def "predict: GROUP BY or OVER"() {
        given: "the same count, folded and kept"
        def grouped = firstCell('''
            SELECT COUNT(*) FROM (
              SELECT "CategoryID", COUNT(*) AS "Products"
              FROM "Products"
              GROUP BY "CategoryID"
            ) g
        ''')
        def windowed = firstCell('''
            SELECT COUNT(*) FROM (
              SELECT "ProductName", COUNT(*) OVER (PARTITION BY "CategoryID") AS "Products"
              FROM "Products"
            ) w
        ''')
        def beside = firstCell('''
            SELECT "Products" FROM (
              SELECT "ProductName", COUNT(*) OVER (PARTITION BY "CategoryID") AS "Products"
              FROM "Products"
            ) w
            WHERE "ProductName" = 'Alpine Ale'
        ''')

        expect:
        grouped == ___
        windowed == ___
        beside == ___
    }

    // 3) ROW_NUMBER: THE LATEST PRICE CHANGE OF EACH DRINK. Number each drink's price changes so
    //    that number 1 is its LATEST change; the outer query keeps number 1. Fill in the OVER (…):
    //    which rows are numbered together, and in what order.
    //    (Ten drinks, one row each. No product changed price twice on one day, so the date happens
    //    not to tie here: give the ORDER BY a second key that cannot tie anyway, the koan file's
    //    rule 3. Highland Ale's latest change was a cut. DuckDB shows the prices with four
    //    decimals: 39.1000 is 39.1.)
    def "ROW_NUMBER: the latest price change of each drink"() {
        expect:
        shouldReturn([["Alpine Ale", 36.7600, 39.1000], ["Classic Tonic", 22.7400, 24.0700], ["Golden Ale", 10.6400, 11.2000],
                      ["Highland Ale", 33.0300, 32.0300], ["Highland Cider", 6.9300, 7.2700], ["Island Ale", 35.9900, 37.5100],
                      ["Meadow Cider", 11.8300, 12.6800], ["Nordic Ale", 9.0500, 9.6900], ["Smoked Cider", 16.9100, 18.2400],
                      ["Spiced Cola", 23.0000, 23.9100]], '''
            WITH numbered AS (
              SELECT p."ProductName", pc."OldPrice", pc."NewPrice",
                     ROW_NUMBER() OVER (___) AS rn
              FROM "PriceChanges" pc
              JOIN "Products" p ON p."ProductID" = pc."ProductID"
              WHERE p."CategoryID" = 1
            )
            SELECT "ProductName", "OldPrice", "NewPrice"
            FROM numbered
            WHERE rn = 1
            ORDER BY "ProductName"
        ''')
    }

    // 4) FILTER OUTSIDE. Which seafood products cost more than their category's average? The
    //    WITH step puts the category's average beside every product; the WHERE cannot use the
    //    window function itself, so it filters OUTSIDE, on the step's column. Fill in the
    //    condition that keeps the products above their average.
    //    (Three products; Seafood's average is 22.00.)
    def "filter outside: the seafood above its category's average"() {
        expect:
        shouldReturn([["Stone Mussels", 39.4000, 22.00], ["Rustic Herring", 38.4800, 22.00], ["Old Town Kelp", 36.3000, 22.00]], '''
            WITH priced AS (
              SELECT "ProductName", "CategoryID", "UnitPrice",
                     ROUND(AVG("UnitPrice") OVER (PARTITION BY "CategoryID"), 2) AS "Category average"
              FROM "Products"
            )
            SELECT "ProductName", "UnitPrice", "Category average"
            FROM priced
            WHERE "CategoryID" = 8
              AND ___
            ORDER BY "UnitPrice" DESC
        ''')
    }

    // 5) PREDICT: WHERE THE WHERE GOES. The same COUNT(*) OVER (), the whole result as one group,
    //    and the same filter to the Dairy products, in two places. The facts you need: there are
    //    80 products, ten of them Dairy (category 4), and the WHERE runs before the window
    //    function of its own query.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · the number beside each Dairy product when the WHERE is in the same query
    //      · the number beside each Dairy product when the count is taken in a WITH step and the
    //        WHERE is outside it
    def "predict: where the WHERE goes"() {
        given: "one count, the filter in two places"
        def sameQuery = firstCell('''
            SELECT COUNT(*) OVER () AS "Counted"
            FROM "Products"
            WHERE "CategoryID" = 4
            LIMIT 1
        ''')
        def outside = firstCell('''
            WITH counted AS (
              SELECT "CategoryID", COUNT(*) OVER () AS "Counted"
              FROM "Products"
            )
            SELECT "Counted" FROM counted
            WHERE "CategoryID" = 4
            LIMIT 1
        ''')

        expect:
        sameQuery == ___
        outside == ___
    }

    // 6) A TIE PLACED TOGETHER, THE NEXT PLACE SKIPPED. The ten Dairy products by price, most expensive first.
    //    Alpine Butter and Heritage Gouda cost the same, 43.12: they share second place, and the
    //    next product is FOURTH, because three products are ahead of it. Fill in the
    //    function that places them that way.
    //    (One of ROW_NUMBER, RANK and DENSE_RANK; the koan file's rule 4 says which.)
    def "a tie placed together, the next place skipped"() {
        expect:
        shouldReturn([["Smoked Feta", 53.0400, 1], ["Alpine Butter", 43.1200, 2], ["Heritage Gouda", 43.1200, 2],
                      ["Coastal Parmesan", 35.4700, 4], ["Highland Yoghurt", 30.0600, 5], ["Rustic Butter", 15.7400, 6],
                      ["Harvest Butter", 12.7300, 7], ["Island Cheddar", 11.1500, 8], ["Classic Feta", 11.1000, 9],
                      ["Heritage Butter", 9.3800, 10]], '''
            SELECT "ProductName", "UnitPrice",
                   ___() OVER (ORDER BY "UnitPrice" DESC) AS "Place"
            FROM "Products"
            WHERE "CategoryID" = 4
            ORDER BY "UnitPrice" DESC, "ProductName"
        ''')
    }

    // 7) PREDICT: THE TOP TWO AND THE TOP THREE, THREE WAYS. Every category's products numbered
    //    by price, most expensive first, with ROW_NUMBER, RANK and DENSE_RANK. The facts you
    //    need: 8 categories of ten products; in ONE category, Dairy, two products tie, and they
    //    tie for second place (koan 6); no other two products in a category share a price.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many products have a ROW_NUMBER of 2 or less?
    //      · how many have a RANK of 2 or less?
    //      · how many have a RANK of 3 or less?
    //      · how many have a DENSE_RANK of 3 or less?
    def "predict: the top two and the top three, three ways"() {
        given: "the three numberings, counted"
        def counts = rows('''
            WITH ranked AS (
              SELECT ROW_NUMBER() OVER (PARTITION BY "CategoryID" ORDER BY "UnitPrice" DESC, "ProductName") AS rn,
                     RANK() OVER (PARTITION BY "CategoryID" ORDER BY "UnitPrice" DESC) AS rk,
                     DENSE_RANK() OVER (PARTITION BY "CategoryID" ORDER BY "UnitPrice" DESC) AS dr
              FROM "Products"
            )
            SELECT SUM(CASE WHEN rn <= 2 THEN 1 ELSE 0 END),
                   SUM(CASE WHEN rk <= 2 THEN 1 ELSE 0 END),
                   SUM(CASE WHEN rk <= 3 THEN 1 ELSE 0 END),
                   SUM(CASE WHEN dr <= 3 THEN 1 ELSE 0 END)
            FROM ranked
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
        counts[2] == ___
        counts[3] == ___
    }

    // 8) SUM OVER: A ROW BESIDE ITS GROUP'S TOTAL. Which products hold the biggest share of their
    //    category's stock? Beside each product, its category's total "UnitsInStock", and the
    //    product's share of it. Fill in both OVER (…): the total is the CATEGORY's, not the
    //    whole shop's.
    //    (The top five: Rustic Toffee holds 104 of its category's 504 units, 20.6 %.)
    def "SUM OVER: each product's share of its category's stock"() {
        expect:
        shouldReturn([["Rustic Toffee", 104, 504, 20.6], ["Riverside Nougat", 100, 504, 19.8], ["Smoked Feta", 116, 602, 19.3],
                      ["Spiced Ham", 104, 544, 19.1], ["Harvest Butter", 111, 602, 18.4]], '''
            SELECT "ProductName", "UnitsInStock",
                   SUM("UnitsInStock") OVER (___) AS "Category stock",
                   ROUND(100.0 * "UnitsInStock" / SUM("UnitsInStock") OVER (___), 1) AS "Share %"
            FROM "Products"
            ORDER BY "Share %" DESC, "ProductName"
            LIMIT 5
        ''')
    }

    // 9) PREDICT: THE LATEST DAY OF EACH PRODUCT'S STOCK MOVEMENTS. "MovementDate" is a DATE, and
    //    a product can move several times in one day. Two counts: each product's latest day
    //    joined back to its movements, and ROW_NUMBER with the movement's ID as the second key.
    //    The facts you need: all 80 products have moved, and on its latest day 73 products moved
    //    once, 6 moved twice and 1 moved five times.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the join back return?
    //      · how many rows have ROW_NUMBER = 1?
    def "predict: the latest day of each product's stock movements"() {
        given: "the latest day, two ways"
        def joinedBack = firstCell('''
            SELECT COUNT(*)
            FROM "StockMovements" m
            JOIN (SELECT "ProductID", MAX("MovementDate") AS "Latest"
                  FROM "StockMovements"
                  GROUP BY "ProductID") l
              ON l."ProductID" = m."ProductID" AND m."MovementDate" = l."Latest"
        ''')
        def numbered = firstCell('''
            WITH numbered AS (
              SELECT ROW_NUMBER() OVER (PARTITION BY "ProductID"
                                        ORDER BY "MovementDate" DESC, "MovementID" DESC) AS rn
              FROM "StockMovements"
            )
            SELECT COUNT(*) FROM numbered WHERE rn = 1
        ''')

        expect:
        joinedBack == ___
        numbered == ___
    }

    // 10) ROW_NUMBER FINDS THE COPIES. A stock count came in twice, and some lines are copies: the
    //     same product with the same count. A COPY is equal in EVERY column, so number the rows
    //     within each group of equal rows; number 1 is the one to keep. No ORDER BY is needed
    //     inside the OVER this time: the copies are equal in every column, so whichever one gets
    //     number 1, the same row is kept. Fill in the OVER (…).
    //     (The list is typed into the query with VALUES, eight lines. Product 13 was counted twice
    //     with two different counts: that is not a copy, keep both. Five rows are kept.)
    def "ROW_NUMBER: the copies in a stock count sent twice"() {
        expect:
        shouldReturn([[11, 40], [12, 15], [13, 8], [13, 9], [14, 22]], '''
            WITH stock_count("ProductID", "Counted") AS (
              VALUES (11, 40), (12, 15), (12, 15), (13, 8), (13, 9), (14, 22), (14, 22), (14, 22)
            ),
            numbered AS (
              SELECT "ProductID", "Counted",
                     ROW_NUMBER() OVER (___) AS rn
              FROM stock_count
            )
            SELECT "ProductID", "Counted"
            FROM numbered
            WHERE rn = 1
            ORDER BY "ProductID", "Counted"
        ''')
    }

    // 11) The whole thing — no scaffolding.
    //     THE QUESTION: what is the most expensive product of each category?
    //       · one row per category: its "CategoryName", the "ProductName" and its "UnitPrice"
    //       · if two products ever tie for the top of a category, keep both (no category's top
    //         is tied today, so you will see one row each)
    //       · by category name
    //     (Eight rows, Beverages' Alpine Ale first. The lesson's shape: number in a WITH step,
    //     keep number 1 outside it.)
    def "write the whole thing: each category's most expensive product"() {
        expect:
        shouldReturn([["Beverages", "Alpine Ale", 39.1000], ["Condiments", "Highland Syrup", 48.0100],
                      ["Confections", "Smoked Fudge", 50.7300], ["Dairy Products", "Smoked Feta", 53.0400],
                      ["Grains/Cereals", "Coastal Crispbread", 24.2500], ["Meat/Poultry", "Harvest Chicken Pie", 81.0000],
                      ["Produce", "Rustic Dried Pears", 38.6200], ["Seafood", "Stone Mussels", 39.4000]], '''
            ___
        ''')
    }
}
