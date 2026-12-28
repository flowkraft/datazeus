package datazeus.learnsql.series2._56

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 56   UPSERT & MERGE                  ║
 * ║                          Insert or Update, and Imports You Can Run Twice ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * STATEMENT. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _56  (Windows)   ./zeus.sh koans learnsql series2 _56  (macOS/Linux)
 *
 * KOANS 1, 3, 4 AND 6 ARE PREDICTIONS: the statements are written for you, and each `___` is
 * your answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * NOTHING HERE CHANGES YOUR DATABASE. Each koan makes its own small copy of a table, as the
 * lesson does (CREATE TABLE … AS, then a key with ALTER TABLE … ADD PRIMARY KEY), and drops it
 * when it is done; a statement you write runs inside a transaction that is rolled back, on a
 * throwaway copy of the database anyway. To try one by hand on the PostgreSQL in CloudBeaver,
 * do what the lesson does: make the copy, BEGIN; first, read your count, ROLLBACK;, DROP the copy.
 *
 * ── THE SHAPE, AND THE LESSON'S FOUR RULES FOR AN IMPORT ────────────────────
 *
 *     INSERT INTO t (cols) VALUES (…), (…)               <- or INSERT INTO t (cols) SELECT …
 *     ON CONFLICT (key) DO NOTHING;                       <- a row whose key is there: skipped
 *
 *     INSERT INTO t (cols) VALUES (…), (…)
 *     ON CONFLICT (key) DO UPDATE
 *     SET col = EXCLUDED.col;                             <- EXCLUDED, a fixed word: the incoming row
 *
 *     MERGE INTO t USING (…) AS s (cols) ON t.key = s.key
 *     WHEN MATCHED THEN UPDATE SET col = s.col
 *     WHEN NOT MATCHED THEN INSERT (cols) VALUES (s.…);
 *
 *   1. Before the first import, put a key on the column that identifies a row. Without one, a
 *      plain INSERT run twice adds the same rows again; with one, its second run fails.
 *   2. ON CONFLICT DO NOTHING: an import you can run twice. With no key, ON CONFLICT is refused.
 *   3. ON CONFLICT DO UPDATE with EXCLUDED, or MERGE: insert or update in one statement. MERGE
 *      runs on a table with no key too; keep the key anyway.
 *   4. Send only one source row for each key. The same key twice in one statement: PostgreSQL
 *      refuses it, and DuckDB writes it without a word; which row it keeps is luck, not a rule.
 *
 * ── THESE ARE NOT THE LESSON'S STATEMENTS ───────────────────────────────────
 *
 * The same ideas, on DIFFERENT TABLES. The lesson imports a supplier's price list into a copy
 * of its products. Here you add regions, a courier and categories, update a phone number, rename
 * a category, set one supplier's prices back to the start of 2023, import categories into a copy
 * with no key, and bring the regions up to date from a list of changes.
 *
 * TEN KOANS, EASIEST FIRST:
 *   1    predict: a plain INSERT, run twice, with no key
 *   2    ON CONFLICT DO NOTHING: a new courier, imported twice
 *   3    predict: two runs of DO NOTHING, one row already there
 *   4    predict: the same INSERT twice, with a key on the copy
 *   5    ON CONFLICT DO UPDATE: a new phone number, and a new courier
 *   6    predict: the rows a DO UPDATE reports, with and without a WHERE
 *   7    one source row per key: the prices at the start of 2023
 *   8    MERGE: the couriers' import, written as MERGE
 *   9    MERGE needs no key: the categories, imported again
 *   10   write the whole thing: the regions, renamed from a list of changes
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Region" — 4 rows. "RegionID" (1 to 4), "RegionDescription" ('Northern', 'Southern',
 *     'Western', 'Eastern').
 *   "Shippers" — 4 rows, the couriers. "ShipperID" (1 to 4), "CompanyName", "Phone".
 *   "Categories" — 8 rows. "CategoryID" (1 to 8), "CategoryName" (5 is 'Grains/Cereals',
 *     8 is 'Seafood').
 *   "Products" — 80 rows. "ProductID", "ProductName", "SupplierID", "UnitPrice" (to the cent).
 *   "PriceChanges" — 255 rows, every price change so far. "PriceChangeID", "ProductID",
 *     "ChangedDate" (a DATE), "OldPrice", "NewPrice". Each product's last "NewPrice" is its
 *     "UnitPrice" now.
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class UpsertAndMergeKoans extends NorthwindCoKoanBase {

    // 1) PREDICT: A PLAIN INSERT, RUN TWICE, WITH NO KEY. A copy of the 4 regions is made with
    //    CREATE TABLE … AS (no key: a copy made that way never has one), and the same INSERT of a
    //    fifth region, 5 'Central', runs twice.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the copy have after the two runs?
    //      · how many different "RegionID"s?
    def "predict: a plain INSERT, run twice, with no key"() {
        given: "a copy with no key, and the same INSERT twice"
        db.execute('CREATE TABLE region_copy AS SELECT * FROM "Region"')
        db.execute('''INSERT INTO region_copy ("RegionID", "RegionDescription") VALUES (5, 'Central')''')
        db.execute('''INSERT INTO region_copy ("RegionID", "RegionDescription") VALUES (5, 'Central')''')
        def counts = rows('SELECT COUNT(*), COUNT(DISTINCT "RegionID") FROM region_copy')[0]

        expect:
        counts[0] == ___
        counts[1] == ___

        cleanup:
        db.execute('DROP TABLE IF EXISTS region_copy')
    }

    // 2) ON CONFLICT DO NOTHING: A NEW COURIER, IMPORTED TWICE. A copy of the couriers, with its
    //    key. Courier 5, Alpine Freight, has already been imported once. Finish the same INSERT so
    //    a second run skips it instead of failing on the key.
    //    (The koan then counts the couriers, and how many of them are number 5: 5, and 1.)
    def "ON CONFLICT DO NOTHING: a new courier, imported twice"() {
        given: "a copy of the couriers, with its key"
        db.execute('CREATE TABLE shippers_copy AS SELECT * FROM "Shippers"')
        db.execute('ALTER TABLE shippers_copy ADD PRIMARY KEY ("ShipperID")')

        expect:
        shouldChange([[5, 1]], '''
            INSERT INTO shippers_copy ("ShipperID", "CompanyName", "Phone")
            VALUES (5, 'Alpine Freight', '+41 44 668 1800')
            ___
        ''', '''
            SELECT COUNT(*), SUM(CASE WHEN "ShipperID" = 5 THEN 1 ELSE 0 END) FROM shippers_copy
        ''', ['''
            INSERT INTO shippers_copy ("ShipperID", "CompanyName", "Phone")
            VALUES (5, 'Alpine Freight', '+41 44 668 1800')
        '''])

        cleanup:
        db.execute('DROP TABLE IF EXISTS shippers_copy')
    }

    // 3) PREDICT: TWO RUNS OF DO NOTHING, ONE ROW ALREADY THERE. A copy of the 8 categories, with
    //    its key. A list of three arrives: 8 'Seafood' (already there), 9 'Bakery' and
    //    10 'Frozen Foods'. The INSERT … ON CONFLICT DO NOTHING runs twice.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the first run report?
    //      · how many does the second run report?
    //      · how many categories does the copy have after both?
    def "predict: two runs of DO NOTHING, one row already there"() {
        given: "a copy with its key, and the same list imported twice"
        db.execute('CREATE TABLE categories_copy AS SELECT "CategoryID", "CategoryName" FROM "Categories"')
        db.execute('ALTER TABLE categories_copy ADD PRIMARY KEY ("CategoryID")')
        def load = '''INSERT INTO categories_copy ("CategoryID", "CategoryName")
                      VALUES (8, 'Seafood'), (9, 'Bakery'), (10, 'Frozen Foods')
                      ON CONFLICT ("CategoryID") DO NOTHING'''
        def first = db.executeUpdate(load)
        def second = db.executeUpdate(load)
        def after = firstCell('SELECT COUNT(*) FROM categories_copy')

        expect:
        first == ___
        second == ___
        after == ___

        cleanup:
        db.execute('DROP TABLE IF EXISTS categories_copy')
    }

    // 4) PREDICT: THE SAME INSERT TWICE, WITH A KEY ON THE COPY. Koan 1 again, with one change: the
    //    copy of the 4 regions gets its key first (ALTER TABLE … ADD PRIMARY KEY). The same INSERT of
    //    region 5, 'Central', runs twice, with no BEGIN: each INSERT is kept or refused on its own.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the first INSERT report?
    //      · does the second INSERT fail? (true or false)
    //      · how many rows does the copy have after the two runs?
    def "predict: the same INSERT twice, with a key on the copy"() {
        given: "a copy with its key, and the same INSERT twice"
        db.execute('CREATE TABLE region_copy AS SELECT * FROM "Region"')
        db.execute('ALTER TABLE region_copy ADD PRIMARY KEY ("RegionID")')
        def load = '''INSERT INTO region_copy ("RegionID", "RegionDescription") VALUES (5, 'Central')'''
        def first = db.executeUpdate(load)
        def secondFailed = false
        try {
            db.executeUpdate(load)
        } catch (Exception e) {
            secondFailed = true
        }
        def after = firstCell('SELECT COUNT(*) FROM region_copy')

        expect:
        first == ___
        secondFailed == ___
        after == ___

        cleanup:
        db.execute('DROP TABLE IF EXISTS region_copy')
    }

    // 5) ON CONFLICT DO UPDATE: A NEW PHONE NUMBER, AND A NEW COURIER. The couriers' list has
    //    United Package (2) on a new number, +49 30 901899, and the new courier 5, Alpine Freight.
    //    Fill in the SET: the copy takes the incoming phone number when the courier is already
    //    there (EXCLUDED, a fixed word, is the incoming row).
    //    (The koan then reads the whole copy: five couriers, 2 on its new number.)
    def "ON CONFLICT DO UPDATE: a new phone number, and a new courier"() {
        given: "a copy of the couriers, with its key"
        db.execute('CREATE TABLE shippers_copy AS SELECT * FROM "Shippers"')
        db.execute('ALTER TABLE shippers_copy ADD PRIMARY KEY ("ShipperID")')

        expect:
        shouldChange([[1, "Speedy Express", "+44 20 7946 0101"], [2, "United Package", "+49 30 901899"],
                      [3, "Federal Shipping", "+1 206 555 0199"], [4, "Northern Freight Lines", "+46 8 505 000"],
                      [5, "Alpine Freight", "+41 44 668 1800"]], '''
            INSERT INTO shippers_copy ("ShipperID", "CompanyName", "Phone")
            VALUES (2, 'United Package', '+49 30 901899'),
                   (5, 'Alpine Freight', '+41 44 668 1800')
            ON CONFLICT ("ShipperID") DO UPDATE
            SET ___
        ''', '''
            SELECT "ShipperID", "CompanyName", "Phone" FROM shippers_copy ORDER BY "ShipperID"
        ''')

        cleanup:
        db.execute('DROP TABLE IF EXISTS shippers_copy')
    }

    // 6) PREDICT: THE ROWS A DO UPDATE REPORTS, WITH AND WITHOUT A WHERE. A copy of the 8
    //    categories, with its key. The list that arrives is all 8, and only one name is new:
    //    5 is now 'Grains & Cereals'. The same DO UPDATE runs twice, each time inside a
    //    transaction that is rolled back: once as it is, once with a WHERE that updates a row
    //    only when its name really changes.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the first DO UPDATE report?
    //      · how many does the one with the WHERE report?
    def "predict: the rows a DO UPDATE reports, with and without a WHERE"() {
        given: "the same list, upserted twice"
        db.execute('CREATE TABLE categories_copy AS SELECT "CategoryID", "CategoryName" FROM "Categories"')
        db.execute('ALTER TABLE categories_copy ADD PRIMARY KEY ("CategoryID")')
        def load = '''INSERT INTO categories_copy ("CategoryID", "CategoryName")
                      SELECT "CategoryID", CASE WHEN "CategoryID" = 5 THEN 'Grains & Cereals' ELSE "CategoryName" END
                      FROM "Categories"
                      ON CONFLICT ("CategoryID") DO UPDATE
                      SET "CategoryName" = EXCLUDED."CategoryName"'''
        db.execute('BEGIN TRANSACTION')
        def plain = db.executeUpdate(load)
        db.execute('ROLLBACK')
        db.execute('BEGIN TRANSACTION')
        def withWhere = db.executeUpdate(load + '\nWHERE categories_copy."CategoryName" <> EXCLUDED."CategoryName"')
        db.execute('ROLLBACK')

        expect:
        plain == ___
        withWhere == ___

        cleanup:
        db.execute('DROP TABLE IF EXISTS categories_copy')
    }

    // 7) ONE SOURCE ROW PER KEY: THE PRICES AT THE START OF 2023. A copy of supplier 6's six
    //    products and their prices, with its key. Set each one back to the price it had on
    //    1 January 2023: the "NewPrice" of its LAST change before that day. A product with no
    //    change before 2023 keeps the price it has.
    //    Fed every change before 2023 (10 rows for 5 products) instead, the INSERT would meet the
    //    same key twice in one statement: PostgreSQL refuses it, and DuckDB writes it without a word
    //    (here each product would end on its OLDEST price: which row wins is luck, not a rule).
    //    Fill in the WITH step: supplier 6's changes before 2023, one row per CHANGE, with its
    //    "ProductID", "NewPrice" and "rn": each product's changes numbered, the newest 1.
    //    (The koan then reads the copy: Meadow Cider 9 at 10.64, Riverside Bacon 46 unchanged.)
    def "one source row per key: the prices at the start of 2023"() {
        given: "a copy of supplier 6's prices, with its key"
        db.execute('CREATE TABLE prices_copy AS SELECT "ProductID", "UnitPrice" FROM "Products" WHERE "SupplierID" = 6')
        db.execute('ALTER TABLE prices_copy ADD PRIMARY KEY ("ProductID")')

        expect:
        shouldChange([[9, 10.64], [31, 11.51], [40, 36.11], [45, 19.82], [46, 18.76], [69, 6.75]], '''
            WITH latest AS (
                ___
            )
            INSERT INTO prices_copy ("ProductID", "UnitPrice")
            SELECT "ProductID", "NewPrice" FROM latest WHERE rn = 1
            ON CONFLICT ("ProductID") DO UPDATE
            SET "UnitPrice" = EXCLUDED."UnitPrice"
        ''', '''
            SELECT "ProductID", "UnitPrice" FROM prices_copy ORDER BY "ProductID"
        ''')

        cleanup:
        db.execute('DROP TABLE IF EXISTS prices_copy')
    }

    // 8) MERGE: THE COURIERS' IMPORT, WRITTEN AS MERGE. The same list as koan 5, the same copy. Fill in
    //    the two WHEN clauses: a courier already there takes the incoming phone number, and a
    //    courier not there yet is inserted, all three columns.
    //    (The koan then reads the whole copy: the same five rows as koan 5.)
    def "MERGE: the couriers' import, written as MERGE"() {
        given: "a copy of the couriers, with its key"
        db.execute('CREATE TABLE shippers_copy AS SELECT * FROM "Shippers"')
        db.execute('ALTER TABLE shippers_copy ADD PRIMARY KEY ("ShipperID")')

        expect:
        shouldChange([[1, "Speedy Express", "+44 20 7946 0101"], [2, "United Package", "+49 30 901899"],
                      [3, "Federal Shipping", "+1 206 555 0199"], [4, "Northern Freight Lines", "+46 8 505 000"],
                      [5, "Alpine Freight", "+41 44 668 1800"]], '''
            MERGE INTO shippers_copy AS t
            USING (VALUES (2, 'United Package', '+49 30 901899'),
                          (5, 'Alpine Freight', '+41 44 668 1800')) AS s ("ShipperID", "CompanyName", "Phone")
            ON t."ShipperID" = s."ShipperID"
            ___
        ''', '''
            SELECT "ShipperID", "CompanyName", "Phone" FROM shippers_copy ORDER BY "ShipperID"
        ''')

        cleanup:
        db.execute('DROP TABLE IF EXISTS shippers_copy')
    }

    // 9) MERGE NEEDS NO KEY: THE CATEGORIES, IMPORTED AGAIN. A copy of the 8 categories with NO key
    //    (CREATE TABLE … AS only, as in koan 1), and 9 'Bakery' already in it from a first import.
    //    The next list brings 9 under a new name, 'Bakery & Pastry', and a new one, 10 'Frozen Foods'.
    //    With no key, ON CONFLICT is refused, and a plain INSERT would put 9 in twice. Fill in the
    //    rest of the MERGE: the match on "CategoryID", a category already there takes the incoming
    //    name, and a new one is inserted.
    //    (The koan then reads categories 8 and up: 8, 9 and 10, each once. On a real table keep
    //    the key anyway: it keeps each category in the table once, so an incoming row matches one
    //    row at most.)
    def "MERGE needs no key: the categories, imported again"() {
        given: "a copy of the categories with no key"
        db.execute('CREATE TABLE categories_copy AS SELECT "CategoryID", "CategoryName" FROM "Categories"')

        expect:
        shouldChange([[8, "Seafood"], [9, "Bakery & Pastry"], [10, "Frozen Foods"]], '''
            MERGE INTO categories_copy AS t
            USING (VALUES (9, 'Bakery & Pastry'), (10, 'Frozen Foods')) AS s ("CategoryID", "CategoryName")
            ___
        ''', '''
            SELECT "CategoryID", "CategoryName" FROM categories_copy WHERE "CategoryID" >= 8 ORDER BY "CategoryID"
        ''', ['''
            INSERT INTO categories_copy ("CategoryID", "CategoryName") VALUES (9, 'Bakery')
        '''])

        cleanup:
        db.execute('DROP TABLE IF EXISTS categories_copy')
    }

    // 10) The whole thing — no scaffolding.
    //    THE QUESTION: the regions' names arrive as a list of changes, region_list ("RegionID",
    //    "RegionDescription", "ChangedDate"), made for you: one row each time a region got a name.
    //    1 became 'North' and 2 'South' on 1 March 2024; a new region, 5, was 'Central' from
    //    10 February 2024 and 'Midlands' from 20 May 2024. Write the one statement that brings
    //    region_copy (made for you, with its key) up to date from it: each region at its newest
    //    name, 5 added, 3 and 4 left as they are. ON CONFLICT or MERGE, as you like.
    //    (The koan then reads the copy: five regions. Sorting the list by date does not give one
    //    row per region: DuckDB may land the right name by luck, and PostgreSQL refuses it.)
    def "write the whole thing: the regions, renamed from a list of changes"() {
        given: "a copy of the regions, with its key"
        db.execute('CREATE TABLE region_copy AS SELECT * FROM "Region"')
        db.execute('ALTER TABLE region_copy ADD PRIMARY KEY ("RegionID")')

        expect:
        shouldChange([[1, "North"], [2, "South"], [3, "Western"], [4, "Eastern"], [5, "Midlands"]], '''
            ___
        ''', '''
            SELECT "RegionID", "RegionDescription" FROM region_copy ORDER BY "RegionID"
        ''', ['''
            CREATE TABLE region_list AS
            SELECT * FROM (VALUES (1, 'North', DATE '2024-03-01'), (2, 'South', DATE '2024-03-01'),
                                  (5, 'Central', DATE '2024-02-10'), (5, 'Midlands', DATE '2024-05-20'))
                 AS v ("RegionID", "RegionDescription", "ChangedDate")
        '''])

        cleanup:
        db.execute('DROP TABLE IF EXISTS region_copy')
    }
}
