package datazeus.learnsql.series2._55

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 55   INSERT, UPDATE & DELETE         ║
 * ║                                     Change the Data, Safely              ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * STATEMENT. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _55  (Windows)   ./zeus.sh koans learnsql series2 _55  (macOS/Linux)
 *
 * KOANS 1, 5, 8 AND 12 ARE PREDICTIONS: the statements are written for you, and each `___` is
 * your answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 * KOANS 4 AND 11 ARE DIAGNOSES: the comment shows a statement somebody ran and what it did;
 * you write the one that does what they meant.
 *
 * NOTHING HERE CHANGES YOUR DATABASE. The koans run on a throwaway copy of it, and each koan undoes
 * its change with a ROLLBACK, so every koan starts from the same data. (Koan 12 also runs a COMMIT,
 * on a small table it creates and drops itself.) To try a statement yourself on the PostgreSQL in
 * CloudBeaver, do what the lesson does: BEGIN; then the statement, a SELECT to check it, and ROLLBACK;.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     BEGIN;
 *     SELECT … FROM t WHERE <the rows to change>;        <- first: which rows, and how many?
 *     UPDATE t SET col = <new value> WHERE <the same>;    <- the same WHERE, now with UPDATE
 *     INSERT INTO t (cols) VALUES (…), (…);               <- new rows, typed in
 *     INSERT INTO t (cols) SELECT …;                      <- new rows, taken from a SELECT
 *     DELETE FROM t WHERE <the rows to remove>;
 *     SELECT COUNT(*) …;                                  <- check the result
 *     ROLLBACK;   or   COMMIT;                            <- undo everything since BEGIN, or save it
 *
 *   1. Before an UPDATE or a DELETE, run a SELECT with the same WHERE, and note the number of rows.
 *   2. Give the UPDATE only one source row for each row it changes.
 *   3. Add a condition that skips the rows that are already correct. An UPDATE reports every row
 *      that its WHERE matched, even a row whose value stays the same.
 *   4. BEGIN, make the change, check the number of rows, then COMMIT or ROLLBACK.
 *
 * ── THESE ARE NOT THE LESSON'S STATEMENTS ───────────────────────────────────
 *
 * The same ideas on DIFFERENT TABLES. The lesson fills in missing ship dates, creates the missing
 * invoices and deletes the extra rows of a courier's file. Here you raise a supplier's prices and
 * record the change, add two suppliers, correct the stock, and receive a delivery.
 *
 * THIRTEEN KOANS, EASIEST FIRST:
 *   1    predict: BEGIN, a DELETE, then ROLLBACK
 *   2    SELECT before the UPDATE: a supplier's price rise
 *   3    UPDATE: the price rise itself
 *   4    diagnose: an UPDATE with no WHERE
 *   5    predict: the number of rows an UPDATE reports
 *   6    INSERT … VALUES: two new suppliers
 *   7    INSERT … SELECT: the price rise, recorded
 *   8    predict: a view and a snapshot after the change
 *   9    UPDATE … FROM: the last price change, cancelled
 *  10    the standard way, a subquery in SET: the stock, corrected
 *  11    diagnose: a DELETE that took every copy
 *  12    predict: one COMMIT, then one ROLLBACK
 *  13    write the whole thing: the Italian deliveries, received
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Products" — 80 rows. "ProductID", "ProductName", "SupplierID" (-> "Suppliers"),
 *     "UnitPrice" (to the cent), "UnitsInStock" (the sum of the product's "StockMovements"),
 *     "UnitsOnOrder" (units ordered from the supplier, not yet delivered), "Discontinued"
 *     (true for 6 products, false for the other 74).
 *   "PriceChanges" — 255 rows, every price change so far. "PriceChangeID" (1 to 255),
 *     "ProductID", "ChangedDate" (a DATE), "OldPrice", "NewPrice". Each product's last
 *     "NewPrice" is its "UnitPrice" now.
 *   "Suppliers" — 20 rows. "SupplierID" (1 to 20), "CompanyName", "Country".
 *   "StockMovements" — 29,264 rows, one per movement of stock in (+) or out (-).
 *     "MovementID" (1 to 29264), "ProductID", "MovementDate" (a DATE), "MovementType"
 *     ('Adjustment', 'Receipt', 'Return', 'Sale'), "Quantity", "OrderID" (the customer's
 *     order of a sale or a return; NULL on a receipt).
 *   "Shippers" — 4 rows, the couriers. "ShipperID" (1 to 4), "CompanyName".
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class InsertUpdateDeleteKoans extends NorthwindCoKoanBase {

    // 1) PREDICT: BEGIN, A DELETE, THEN ROLLBACK. There are 80 products, and 6 of them are
    //    discontinued. Below, the 6 are deleted inside a transaction, the products are counted, the
    //    transaction is rolled back, and the products are counted again.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many products are there inside the transaction, after the DELETE?
    //      · how many after the ROLLBACK?
    def "predict: BEGIN, a DELETE, then ROLLBACK"() {
        given: "a DELETE inside a transaction, counted before and after the ROLLBACK"
        db.execute('BEGIN')
        db.execute('DELETE FROM "Products" WHERE "Discontinued"')
        def inside = firstCell('SELECT COUNT(*) FROM "Products"')
        db.execute('ROLLBACK')
        def afterRollback = firstCell('SELECT COUNT(*) FROM "Products"')

        expect:
        inside == ___
        afterRollback == ___
    }

    // 2) SELECT BEFORE THE UPDATE: A SUPPLIER'S PRICE RISE. Bramble Producers (supplier 3) raises its
    //    prices by 5%, on every product it still sells. Before the UPDATE, look at the rows it will
    //    change: fill in the WHERE that returns exactly the products whose price goes up.
    //    (Six rows. Supplier 3 has seven products, and one of them is discontinued.)
    def "SELECT before the UPDATE: a supplier's price rise"() {
        expect:
        shouldReturn([[21, "Classic Oat Flakes", 10.05], [34, "Highland Syrup", 48.01],
                      [41, "Nordic Ale", 9.69], [47, "Spiced Dried Apricots", 27.03],
                      [68, "Smoked Feta", 53.04], [74, "Heritage Pesto", 26.93]], '''
            SELECT "ProductID", "ProductName", "UnitPrice"
            FROM "Products"
            WHERE ___
            ORDER BY "ProductID"
        ''')
    }

    // 3) UPDATE: THE PRICE RISE ITSELF. The WHERE is the one from koan 2, and SELECT is now UPDATE.
    //    Fill in the SET: each of those prices goes up by 5%, rounded to the cent.
    //    (The koan then reads all seven prices of supplier 3: six go up, for example 10.05 becomes
    //    10.55, and the discontinued Nordic Couscous stays at 18.37.)
    def "UPDATE: the price rise itself"() {
        expect:
        shouldChange([[13, 18.37], [21, 10.55], [34, 50.41], [41, 10.17],
                      [47, 28.38], [68, 55.69], [74, 28.28]], '''
            UPDATE "Products"
            SET ___
            WHERE "SupplierID" = 3 AND NOT "Discontinued"
        ''', '''
            SELECT "ProductID", "UnitPrice" FROM "Products" WHERE "SupplierID" = 3 ORDER BY "ProductID"
        ''')
    }

    // 4) DIAGNOSE: AN UPDATE WITH NO WHERE. Somebody was told: "Stop ordering the discontinued
    //    products." They ran
    //        UPDATE "Products" SET "UnitsOnOrder" = 0
    //    and it reported 80 rows. Before it, 58 products had units on order; after it, none had, and
    //    the database showed no error and no warning. Write the WHERE they forgot.
    //    (The koan then counts the products that still have units on order: 53, and none of them is
    //    discontinued.)
    def "diagnose: an UPDATE with no WHERE"() {
        expect:
        shouldChange([[53, 0]], '''
            UPDATE "Products"
            SET "UnitsOnOrder" = 0
            WHERE ___
        ''', '''
            SELECT SUM(CASE WHEN "UnitsOnOrder" > 0 THEN 1 ELSE 0 END),
                   SUM(CASE WHEN "Discontinued" AND "UnitsOnOrder" > 0 THEN 1 ELSE 0 END)
            FROM "Products"
        ''')
    }

    // 5) PREDICT: THE NUMBER OF ROWS AN UPDATE REPORTS. The same change runs twice, each time inside a
    //    transaction that is rolled back. The first UPDATE has WHERE "Discontinued"; the second has one
    //    more condition, AND "UnitsOnOrder" > 0. The facts: 6 products are discontinued, 5 of them have
    //    units on order, and the sixth already has 0.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the first UPDATE report?
    //      · how many rows does the second one report?
    def "predict: the number of rows an UPDATE reports"() {
        given: "the same change, with and without the second condition"
        db.execute('BEGIN')
        def first = db.executeUpdate('UPDATE "Products" SET "UnitsOnOrder" = 0 WHERE "Discontinued"')
        db.execute('ROLLBACK')
        db.execute('BEGIN')
        def second = db.executeUpdate('UPDATE "Products" SET "UnitsOnOrder" = 0 WHERE "Discontinued" AND "UnitsOnOrder" > 0')
        db.execute('ROLLBACK')

        expect:
        first == ___
        second == ___
    }

    // 6) INSERT … VALUES: TWO NEW SUPPLIERS. The company buys from two new suppliers: Fjord Smokehouse
    //    from Norway gets number 21, and Cedar Mills from Canada gets number 22. The table and its
    //    columns are written. Add both rows with one INSERT.
    //    (The koan then reads the suppliers with a number above 20: these two.)
    def "INSERT … VALUES: two new suppliers"() {
        expect:
        shouldChange([[21, "Fjord Smokehouse", "Norway"], [22, "Cedar Mills", "Canada"]], '''
            INSERT INTO "Suppliers" ("SupplierID", "CompanyName", "Country")
            ___
        ''', '''
            SELECT "SupplierID", "CompanyName", "Country" FROM "Suppliers" WHERE "SupplierID" > 20 ORDER BY "SupplierID"
        ''')
    }

    // 7) INSERT … SELECT: THE PRICE RISE, RECORDED. Every price change has a row in "PriceChanges".
    //    Write the SELECT that gives the INSERT one row for each product of koan 2, dated 1 January 2025:
    //      · "PriceChangeID": this table doesn't number its rows by itself, so the new IDs continue from
    //        the highest one in the table, in "ProductID" order
    //      · "OldPrice": the price before the rise, which is the "UnitPrice" now
    //      · "NewPrice": that price plus 5%, rounded to the cent, as in koan 3
    //    (The koan then reads the rows dated 1 January 2025: six, with the IDs 256 to 261.)
    def "INSERT … SELECT: the price rise, recorded"() {
        expect:
        shouldChange([[256, 21, 10.05, 10.55], [257, 34, 48.01, 50.41], [258, 41, 9.69, 10.17],
                      [259, 47, 27.03, 28.38], [260, 68, 53.04, 55.69], [261, 74, 26.93, 28.28]], '''
            INSERT INTO "PriceChanges" ("PriceChangeID", "ProductID", "ChangedDate", "OldPrice", "NewPrice")
            ___
        ''', '''
            SELECT "PriceChangeID", "ProductID", "OldPrice", "NewPrice"
            FROM "PriceChanges"
            WHERE "ChangedDate" = DATE '2025-01-01'
            ORDER BY "PriceChangeID"
        ''')
    }

    // 8) PREDICT: A VIEW AND A SNAPSHOT AFTER THE CHANGE. Inside one transaction, the koan creates a view
    //    of the products with units on order, and a snapshot of them: a table with a copy of the rows.
    //    Then an UPDATE sets the units on order of the discontinued products to 0. The facts: 58 products
    //    have units on order before the UPDATE, and 5 of them are discontinued.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many products does the view return after the UPDATE?
    //      · how many rows does the snapshot have after the UPDATE?
    def "predict: a view and a snapshot after the change"() {
        given: "a view, a snapshot, then the change"
        db.execute('BEGIN')
        db.execute('CREATE VIEW on_order AS SELECT "ProductID" FROM "Products" WHERE "UnitsOnOrder" > 0')
        db.execute('CREATE TABLE on_order_snapshot AS SELECT "ProductID" FROM "Products" WHERE "UnitsOnOrder" > 0')
        db.execute('UPDATE "Products" SET "UnitsOnOrder" = 0 WHERE "Discontinued" AND "UnitsOnOrder" > 0')
        def inTheView = firstCell('SELECT COUNT(*) FROM on_order')
        def inTheSnapshot = firstCell('SELECT COUNT(*) FROM on_order_snapshot')
        db.execute('ROLLBACK')

        expect:
        inTheView == ___
        inTheSnapshot == ___
    }

    // 9) UPDATE … FROM: THE LAST PRICE CHANGE, CANCELLED. Supplier 3 cancels the last price change of each
    //    of its seven products: "UnitPrice" goes back to the "OldPrice" of that change. "PriceChanges" has
    //    several rows for each product, so the WITH step numbers them, and the last change has rn = 1.
    //    Finish the UPDATE: say which list it reads, match each product with its own row in that list, and
    //    change only supplier 3's products.
    //    (The koan reads the seven prices: product 21 is back at 10.38. It also checks the number of rows
    //    that your UPDATE reports: it must be 7, one for each product.)
    def "UPDATE … FROM: the last price change, cancelled"() {
        expect:
        shouldChange([[13, 17.03], [21, 10.38], [34, 45.44], [41, 9.05],
                      [47, 25.63], [68, 49.94], [74, 25.85]], '''
            WITH last_change AS (
                SELECT "ProductID", "OldPrice",
                       ROW_NUMBER() OVER (PARTITION BY "ProductID" ORDER BY "ChangedDate" DESC) AS rn
                FROM "PriceChanges"
            )
            UPDATE "Products" AS p
            SET "UnitPrice" = c."OldPrice"
            ___
        ''', '''
            SELECT "ProductID", "UnitPrice" FROM "Products" WHERE "SupplierID" = 3 ORDER BY "ProductID"
        ''', [], 7)
    }

    // 10) THE STANDARD WAY, A SUBQUERY IN SET: THE STOCK, CORRECTED. On 3 January 2025 the warehouse counted
    //     its stock, and three 'Adjustment' rows went into "StockMovements": -3 and -1 for product 2, +2 for
    //     product 8. "UnitsInStock" must be the sum of all the movements of a product, so it is now wrong for
    //     these two. The WHERE is written: only the products counted that day. Write the subquery, a SELECT
    //     that returns one number for each product. Inside it, the product that the UPDATE is changing is
    //     "Products"."ProductID", with the table's name in front.
    //     (The koan then reads the two products: 75 becomes 71, and 7 becomes 9.)
    def "the standard way, a subquery in SET: the stock, corrected"() {
        expect:
        shouldChange([[2, "Stone Chutney", 71], [8, "Stone Mussels", 9]], '''
            UPDATE "Products"
            SET "UnitsInStock" = (
                ___
            )
            WHERE EXISTS (SELECT 1 FROM "StockMovements" m
                          WHERE m."ProductID" = "Products"."ProductID" AND m."MovementDate" = DATE '2025-01-03')
        ''', '''
            SELECT "ProductID", "ProductName", "UnitsInStock" FROM "Products" WHERE "ProductID" IN (2, 8) ORDER BY "ProductID"
        ''', ['''
            INSERT INTO "StockMovements" ("MovementID", "ProductID", "MovementDate", "MovementType", "Quantity")
            VALUES (29265, 2, DATE '2025-01-03', 'Adjustment', -3),
                   (29266, 8, DATE '2025-01-03', 'Adjustment', 2),
                   (29267, 2, DATE '2025-01-03', 'Adjustment', -1)
        '''])
    }

    // 11) DIAGNOSE: A DELETE THAT TOOK EVERY COPY. An import ran twice by mistake, so the six price changes
    //     that supplier 3 made in 2024 are in "PriceChanges" twice; the second copies have the IDs 256 to 261.
    //     Somebody ran
    //         DELETE FROM "PriceChanges"
    //         WHERE "ProductID" IN (SELECT "ProductID" FROM "PriceChanges"
    //                               GROUP BY "ProductID", "ChangedDate" HAVING COUNT(*) > 1)
    //     and it deleted 25 rows, not 6: every price change that those products ever had. Number the copies
    //     instead, and delete only the extra ones: fill in the WITH step. It returns each "PriceChangeID"
    //     and its number, rn; the copies have the same product and the same date, and the copy with the
    //     smaller ID gets number 1.
    //     (The koan then reads 255 rows again, 255 as the highest ID, and 0 changes that are there twice.)
    def "diagnose: a DELETE that took every copy"() {
        expect:
        shouldChange([[255, 255, 0]], '''
            WITH numbered AS (
                ___
            )
            DELETE FROM "PriceChanges"
            WHERE "PriceChangeID" IN (SELECT "PriceChangeID" FROM numbered WHERE rn > 1)
        ''', '''
            SELECT COUNT(*), MAX("PriceChangeID"),
                   (SELECT COUNT(*) FROM (SELECT "ProductID", "ChangedDate" FROM "PriceChanges"
                                          GROUP BY "ProductID", "ChangedDate" HAVING COUNT(*) > 1) d)
            FROM "PriceChanges"
        ''', ['''
            INSERT INTO "PriceChanges"
            SELECT 255 + ROW_NUMBER() OVER (ORDER BY "PriceChangeID"), "ProductID", "ChangedDate", "OldPrice", "NewPrice"
            FROM "PriceChanges"
            WHERE "ProductID" IN (SELECT "ProductID" FROM "Products" WHERE "SupplierID" = 3)
              AND "ChangedDate" >= DATE '2024-01-01'
        '''])
    }

    // 12) PREDICT: ONE COMMIT, THEN ONE ROLLBACK. On a copy of the 4 couriers, the first transaction deletes
    //     courier 4 and ends with COMMIT. The second one empties the copy with TRUNCATE, which removes every
    //     row, and ends with ROLLBACK.
    //     BEFORE you run anything, replace each ___ with your answer:
    //       · how many couriers does the copy have inside the second transaction, after the TRUNCATE?
    //       · how many after its ROLLBACK?
    //     (PostgreSQL gives the same two answers. MySQL and Oracle don't: they save a TRUNCATE at once.)
    def "predict: one COMMIT, then one ROLLBACK"() {
        given: "two transactions on a copy"
        db.execute('CREATE TABLE shippers_copy AS SELECT * FROM "Shippers"')
        db.execute('BEGIN')
        db.execute('DELETE FROM shippers_copy WHERE "ShipperID" = 4')
        db.execute('COMMIT')
        db.execute('BEGIN')
        db.execute('TRUNCATE shippers_copy')
        def inside = firstCell('SELECT COUNT(*) FROM shippers_copy')
        db.execute('ROLLBACK')
        def afterRollback = firstCell('SELECT COUNT(*) FROM shippers_copy')
        db.execute('DROP TABLE shippers_copy')

        expect:
        inside == ___
        afterRollback == ___
    }

    // 13) The whole thing — no scaffolding.
    //     THE QUESTION: on 2 January 2025, everything that was on order from the Italian suppliers (the
    //     "Suppliers" whose "Country" is 'Italy') was delivered. Write the two statements that receive it, an
    //     INSERT and an UPDATE, each one ending with a semicolon:
    //       · the INSERT adds one 'Receipt' to "StockMovements" for each product with units on order:
    //         "MovementID" (they continue from the highest one, in "ProductID" order), "ProductID",
    //         "MovementDate", "MovementType", and "Quantity" = the product's "UnitsOnOrder"
    //       · the UPDATE adds those units to the product's "UnitsInStock", and sets its "UnitsOnOrder" to 0
    //       · a product with 0 on order is already correct: neither statement touches it
    //     Both belong to one transaction. The koan runs the BEGIN before them and the ROLLBACK after its
    //     check. Which of the two has to run first? Look at what each one reads.
    //     (The koan then reads the eight receipts, with the IDs 29265 to 29272, each beside its product's
    //     new stock and its units on order, now 0.)
    def "write the whole thing: the Italian deliveries, received"() {
        expect:
        shouldChange([[29265, 3, "Receipt", 30, 68, 0], [29266, 6, "Receipt", 10, 75, 0],
                      [29267, 15, "Receipt", 30, 127, 0], [29268, 25, "Receipt", 10, 37, 0],
                      [29269, 28, "Receipt", 10, 47, 0], [29270, 30, "Receipt", 10, 93, 0],
                      [29271, 43, "Receipt", 20, 37, 0], [29272, 63, "Receipt", 30, 62, 0]], '''
            ___
        ''', '''
            SELECT m."MovementID", m."ProductID", m."MovementType", m."Quantity", p."UnitsInStock", p."UnitsOnOrder"
            FROM "StockMovements" m
            JOIN "Products" p ON p."ProductID" = m."ProductID"
            WHERE m."MovementDate" = DATE '2025-01-02'
            ORDER BY m."MovementID"
        ''')
    }
}
