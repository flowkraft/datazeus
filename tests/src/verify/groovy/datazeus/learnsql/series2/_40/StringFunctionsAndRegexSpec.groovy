package datazeus.learnsql.series2._40

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _40
 * "String Functions, LIKE & Regex — Clean Up Messy Real-World Data".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer, the short and the koans put in front of a learner is asserted here. The lesson's
 * scripts, and the sections that run them:
 *
 *    phones-by-how-they-start, phones-like-plus-31, dutch-customers               §1 LIKE matches characters
 *    bracket-phones-two-digit-code, company-names-underscore-unescaped,
 *    company-names-underscore-escaped                                             §2 _ and ESCAPE (1 · 10's promise)
 *    phones-digits-only-starting-31                                               §3 regexp_replace, digits only
 *    tampere-as-typed, tampere-lower-trim, cities-as-written-and-cleaned,
 *    delivery-notes-leave-as-typed, delivery-notes-leave-lower-case               §4 lower(trim()), case-insensitive
 *    contact-names-trim-replace                                                   §5 TRIM and REPLACE
 *    mailing-labels-pipes, mailing-labels-concat-ws                               §6 || and NULL, CONCAT_WS
 *    pack-sizes-as-text, pack-sizes-as-numbers                                    §7 split_part and CAST
 *    cities-per-country-string-agg                                                §8 STRING_AGG (1 · 25's promise)
 *
 * §9 asserts the trailer's rows and numbers, §10 the data facts the lesson and the KOANS' comments
 * lean on, and §11 walks the koans file itself, as written, on both engines, in order — the predictions
 * with their answers — plus, on DuckDB, the comparison exactly as KoanBase makes it (Sql.rows, Groovy ==).
 * §12 asserts the ARTICLE's own figures: its keep blocks' scripts (phone-shapes,
 * bracket-phones-other-codes, cities-split-per-country, mailing-labels-coalesce,
 * mailing-labels-concat-ws-first-three), its side notes, its data model notes and its cheat sheet.
 * §13 asserts the Short's own data (its three customers in Tampere and the rows each of its WHEREs finds).
 *
 * ── TEXT ORDER IS NOT ASSERTED WHERE THE ENGINES DISAGREE ──────────────────────────────────────
 * DuckDB sorts text byte by byte, PostgreSQL by its collation ('TAMPERE' and 'Tampere', '10 off' and
 * '100off' come out in a different order). No slide sorts mixed-case or space-padded text, so every
 * row list below is in an order both engines agree on (an ID, a count, or lower-case text).
 *
 * ── NOTHING HERE CREATES ANYTHING ──────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class StringFunctionsAndRegexSpec extends NorthwindCoGateSpec {

    // --- 1. LIKE MATCHES CHARACTERS -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] call-list: 120 phones — 52 start with +, 28 digits and spaces, 23 with (, 17 with 00"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("phones-by-how-they-start")).collect { [it.Written, it.Phones as int] }

        expect:
        rows == [["starts with +", 52], ["digits and spaces", 28], ["starts with (", 23], ["starts with 00", 17]]
        rows.sum { it[1] } == 120
        (db.firstRow('SELECT count(*) AS n FROM "Customers" WHERE "Phone" IS NULL').n as int) == 0

        and: "13 different shapes of phone number, once every digit is read as 9"
        (db.firstRow('''SELECT COUNT(DISTINCT regexp_replace("Phone", '[0-9]', '9', 'g')) AS n FROM "Customers"''').n as int) == 13

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] plus31 and dutch-five: LIKE '+31%' finds 3; the Netherlands has 5 customers, two written another way"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("phones-like-plus-31")).collect { [it.CompanyName, it.Country, it.Phone] } ==
                [["Amber Fine Foods", "Netherlands", "+31-7317358"], ["Upland Wholefoods", "Netherlands", "+31-8288789"],
                 ["Willow Pantry", "Netherlands", "+31 876 1251"]]
        db.rows(script("dutch-customers")).collect { [it.CompanyName, it.Phone] } ==
                [["Amber Kitchen", "601 5357"], ["Amber Fine Foods", "+31-7317358"], ["Kestrel Trading", "(31) 397-7415"],
                 ["Upland Wholefoods", "+31-8288789"], ["Willow Pantry", "+31 876 1251"]]

        where:
        engine << ENGINES
    }

    // --- 2. _ AND ESCAPE --------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] underscore: '(__) %' fits 19 of the 23 bracket numbers"() {
        given:
        def db = sqlFor(engine)
        def row = db.firstRow(script("bracket-phones-two-digit-code"))

        expect:
        [row.Brackets as int, row["Two digits"] as int] == [23, 19]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] escape: '%_%' matches all 120 company names, the escaped '%\\_%' none"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow(script("company-names-underscore-unescaped")).Names as int) == 120
        (db.firstRow(script("company-names-underscore-escaped")).Names as int) == 0
        (db.firstRow('''SELECT count(*) AS n FROM "Customers" WHERE strpos("CompanyName", '_') > 0''').n as int) == 0

        where:
        engine << ENGINES
    }

    // --- 3. REGEXP_REPLACE, DIGITS ONLY -----------------------------------------------------------------------------

    @Unroll
    def "[#engine] digits: LIKE '31%' on the digits gives 5 rows — 4 Dutch and KEST1, a USA local number 312 1994"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("phones-digits-only-starting-31")).collect { [it.CustomerID, it.Country, it.Phone, it.Digits] }

        expect:
        rows == [["AMBER", "Netherlands", "+31-7317358", "317317358"], ["KEST1", "USA", "312 1994", "3121994"],
                 ["KEST3", "Netherlands", "(31) 397-7415", "313977415"], ["UPLAN", "Netherlands", "+31-8288789", "318288789"],
                 ["WILLO", "Netherlands", "+31 876 1251", "318761251"]]
        rows.count { it[1] == "Netherlands" } == 4

        where:
        engine << ENGINES
    }

    // --- 4. LOWER(TRIM()), CASE-INSENSITIVE --------------------------------------------------------------------------

    @Unroll
    def "[#engine] tampere: = 'Tampere' finds Olive Pantry alone; lower(trim()) finds 3 — TAMPERE, Tampere, 'Tampere '"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("tampere-as-typed")).collect { [it.CompanyName, it.City] } == [["Olive Pantry", "Tampere"]]
        db.rows(script("tampere-lower-trim")).collect { [it.CompanyName, it["City as written"]] } ==
                [["Coastal Grocers", "[TAMPERE]"], ["Olive Pantry", "[Tampere]"], ["Yarrow Pantry", "[Tampere ]"]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] city-count: 58 cities as written, 45 cleaned — thirteen extra spellings"() {
        given:
        def row = sqlFor(engine).firstRow(script("cities-as-written-and-cleaned"))

        expect:
        [row["As written"] as int, row.Cleaned as int] == [58, 45]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] leave-notes: LIKE '%leave%' 0 orders, lower() 65, ILIKE 65; 526 notes, 9,474 orders without one"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow(script("delivery-notes-leave-as-typed")).Orders as int) == 0
        (db.firstRow(script("delivery-notes-leave-lower-case")).Orders as int) == 65
        (db.firstRow('''SELECT count(*) AS n FROM "Orders" WHERE "DeliveryNotes" ILIKE '%leave%' ''').n as int) == 65
        db.firstRow('SELECT count("DeliveryNotes") AS n, count(*) - count("DeliveryNotes") AS z FROM "Orders"')
                .with { [it.n as int, it.z as int] } == [526, 9474]

        and: "the 65 are all one note, with a capital L"
        db.rows('''SELECT "DeliveryNotes" AS d, count(*) AS n FROM "Orders" WHERE lower("DeliveryNotes") LIKE '%leave%' GROUP BY 1''')
                .collect { [it.d, it.n as int] } == [["Leave with reception if nobody answers.", 65]]

        where:
        engine << ENGINES
    }

    // --- 5. TRIM AND REPLACE ----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] names: 7 contact names one character shorter once trimmed and the double space replaced"() {
        given:
        def rows = sqlFor(engine).rows(script("contact-names-trim-replace"))
                .collect { [it["As written"], it.Length as int, it["Cleaned length"] as int] }

        expect:
        rows == [["[Umberto Keller ]", 15, 14], ["[Maria Fischer ]", 14, 13], ["[Maya  Rossi]", 11, 10], ["[Maria  Novak]", 12, 11],
                 ["[Olga  Okafor]", 12, 11], ["[Paula  Rossi]", 12, 11], ["[Ravi Olsen ]", 11, 10]]
        rows.every { it[1] - it[2] == 1 }

        where:
        engine << ENGINES
    }

    def "initcap: PostgreSQL has it, DuckDB has none (said once in the lesson, used nowhere)"() {
        expect:
        sqlFor("postgres").firstRow("SELECT initcap('maya rossi') AS n").n == "Maya Rossi"
        refusal("duckdb", "SELECT initcap('maya rossi') AS n") != null
    }

    // --- 6. || AND NULL, CONCAT_WS ----------------------------------------------------------------------------------

    @Unroll
    def "[#engine] label: joined with ||, 15 labels of 120 (a NULL Region or PostalCode empties the rest); CONCAT_WS 120"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow(script("mailing-labels-pipes")).Labels as int) == 15
        (db.firstRow(script("mailing-labels-concat-ws")).Labels as int) == 120
        (db.firstRow('''SELECT count(*) AS n FROM "Customers" WHERE "Region" IS NOT NULL AND "PostalCode" IS NOT NULL
                          AND "Address" IS NOT NULL AND "City" IS NOT NULL''').n as int) == 15

        where:
        engine << ENGINES
    }

    // --- 7. SPLIT_PART AND CAST -------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] pack sizes: as text 10 .. 48 and then 5; CAST AS INTEGER puts 5 first; 7 sizes, 80 products"() {
        given:
        def db = sqlFor(engine)
        def text = db.rows(script("pack-sizes-as-text")).collect { [it["Pack size"].toString(), it.Products as int] }
        def nums = db.rows(script("pack-sizes-as-numbers")).collect { [it["Pack size"] as int, it.Products as int] }

        expect:
        text == [["10", 14], ["12", 16], ["20", 12], ["24", 14], ["36", 9], ["48", 8], ["5", 7]]
        nums == [[5, 7], [10, 14], [12, 16], [20, 12], [24, 14], [36, 9], [48, 8]]
        nums.sum { it[1] } == 80

        where:
        engine << ENGINES
    }

    // --- 8. STRING_AGG ----------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] string-agg: each country's cities in one cell — Finland, Germany 'berlin, cologne, hamburg, munich', Sweden"() {
        given:
        def rows = sqlFor(engine).rows(script("cities-per-country-string-agg")).collect { [it.Country, it.Cities] }

        expect:
        rows == [["Finland", "helsinki, tampere"], ["Germany", "berlin, cologne, hamburg, munich"], ["Sweden", "gothenburg, stockholm"]]

        where:
        engine << ENGINES
    }

    // --- 9. THE TRAILER ---------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: the five Dutch phones and their digits; Germany's nine cells (Tampere and the note: section 4)"() {
        // learnsql-series2-40-string-functions-and-regex/intro.tsx draws these (DUTCH, TOWNS, NOTE, GERMANY).
        given:
        def db = sqlFor(engine)

        expect: "the five Dutch customers in CustomerID order, their digits; 4 start with 31"
        def dutch = db.rows('''SELECT "CompanyName" AS n, "Phone" AS p, regexp_replace("Phone", '[^0-9]', '', 'g') AS d
                               FROM "Customers" WHERE "Country" = 'Netherlands' ORDER BY "CustomerID"''').collect { [it.n, it.p, it.d] }
        dutch == [["Amber Kitchen", "601 5357", "6015357"], ["Amber Fine Foods", "+31-7317358", "317317358"],
                  ["Kestrel Trading", "(31) 397-7415", "313977415"], ["Upland Wholefoods", "+31-8288789", "318288789"],
                  ["Willow Pantry", "+31 876 1251", "318761251"]]
        dutch.count { it[1].startsWith("+31") } == 3
        dutch.count { it[2].startsWith("31") } == 4

        and: "Germany's nine customers, CustomerID order: five spellings of four cities"
        def germany = db.rows('''SELECT "City" AS c FROM "Customers" WHERE "Country" = 'Germany' ORDER BY "CustomerID"''')*.c
        germany == ["Cologne", "Munich", "Berlin", "Munich", "Hamburg", "Cologne", "Berlin", "munich", "Munich"]
        (germany as Set).size() == 5
        (germany*.toLowerCase() as Set).size() == 4

        where:
        engine << ENGINES
    }

    // --- 10. THE DATA FACTS, AND WHAT THE KOANS STAND ON ------------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Customers': 120, 'Employees': 29, 'Products': 80, 'Categories': 8, 'Suppliers': 20,
         'Shippers': 4, 'Territories': 30, 'Region': 4].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)
        def one = { String q -> db.firstRow(q).values().toList()[0] }

        expect: "koans 1, 2, 10: 29 employees; Dr. once, Mr. 13, Ms. 15; two titles hold a comma, both Team Leader"
        db.rows('''SELECT "TitleOfCourtesy" AS t, count(*) AS n FROM "Employees" GROUP BY 1 ORDER BY 1''')
                .collect { [it.t, it.n as int] } == [["Dr.", 1], ["Mr.", 13], ["Ms.", 15]]
        db.rows('''SELECT "Title" AS t FROM "Employees" WHERE "Title" LIKE '%,%' ORDER BY "EmployeeID"''')*.t ==
                ["Team Leader, Picking", "Team Leader, Goods In"]
        db.rows('''SELECT "Title" AS t, count(*) AS n FROM "Employees" WHERE "Title" LIKE '%Sales%' GROUP BY 1 ORDER BY 1''')
                .collect { [it.t, it.n as int] } == [["Interim Sales Manager", 2], ["Sales Manager", 2], ["Sales Representative", 9]]

        and: "koan 4: the four shippers' phones as written"
        db.rows('''SELECT "Phone" AS p FROM "Shippers" ORDER BY "ShipperID"''')*.p ==
                ["+44 20 7946 0101", "+49 30 901820", "+1 206 555 0199", "+46 8 505 000"]

        and: "koans 5, 6: the Spanish ship cities written five ways; 'Seville' 4, 'Seville ' 154, 'seville' 3"
        (one('''SELECT count(DISTINCT "ShipCity") FROM "Orders" WHERE "ShipCountry" = 'Spain' ''') as int) == 5
        db.rows('''SELECT '[' || "ShipCity" || ']' AS c, count(*) AS n FROM "Orders" WHERE lower(trim("ShipCity")) = 'seville'
                   GROUP BY 1 ORDER BY 2 DESC''').collect { [it.c, it.n as int] } == [["[Seville ]", 154], ["[Seville]", 4], ["[seville]", 3]]
        db.rows('''SELECT DISTINCT "ShipCity" AS c FROM "Orders" WHERE "ShipCountry" = 'Spain' ''')*.c as Set ==
                ["Barcelona", "Madrid", "Seville", "Seville ", "seville"] as Set

        and: "the header: the ship countries are clean"
        (one('SELECT count(DISTINCT "ShipCountry") - count(DISTINCT lower(trim("ShipCountry"))) FROM "Orders"') as int) == 0

        and: "koan 7: 'sweet' once, 'Sweet' once in the categories' descriptions"
        db.rows('''SELECT "CategoryName" AS n FROM "Categories" WHERE "Description" LIKE '%sweet%' ''')*.n == ["Confections"]
        db.rows('''SELECT "CategoryName" AS n FROM "Categories" WHERE "Description" LIKE '%Sweet%' ''')*.n == ["Condiments"]

        and: "koan 8: the call-ahead notes, 'Please call ahead: <name>, <phone>.'; one name has two spaces"
        def names = db.rows('''SELECT split_part(split_part("DeliveryNotes", ': ', 2), ',', 1) AS n FROM "Orders"
                               WHERE "DeliveryNotes" LIKE 'Please call ahead:%' ''')*.n
        names.size() == 54
        names.findAll { it.contains("  ") }.unique() == ["Paula  Rossi"]
        names.every { it == it.trim() }
        (one('''SELECT count(*) FROM "Orders" WHERE "DeliveryNotes" = 'Please call ahead: Anna Rossi, +49-6409179.' ''') as int) > 0

        and: "koan 9: no supplier has a Region"
        db.firstRow('SELECT count(*) AS n, count("Region") AS r FROM "Suppliers"').with { [it.n as int, it.r as int] } == [20, 0]

        and: "koan 11: the pack sizes are 10, 12, 20, 24, 36, 48 and 5"
        db.rows('''SELECT DISTINCT split_part("QuantityPerUnit", ' ', 1) AS s FROM "Products"''')*.s as Set ==
                ["10", "12", "20", "24", "36", "48", "5"] as Set

        and: "koan 13: Finland's ship cities, as typed, five spellings of two cities"
        db.firstRow('''SELECT count(DISTINCT "ShipCity") AS w, count(DISTINCT lower(trim("ShipCity"))) AS c
                       FROM "Orders" WHERE "ShipCountry" = 'Finland' ''').with { [it.w as int, it.c as int] } == [5, 2]

        where:
        engine << ENGINES
    }

    // --- 11. THE KOAN FILE ITSELF, WALKED AS WRITTEN ----------------------------------------------------------------

    @Unroll
    def "[#engine] koan file, as written: all thirteen koans, in order, return exactly what they claim"() {
        expect:
        walkKoans(engine, sqlFor(engine)) == []

        where:
        engine << ENGINES
    }

    def "the koans file compiles, the way zeus koans compiles it"() {
        // Copied from Series 2 · 15's spec (owner 2026-12-02: "add a compile check for the koans file to
        // the spec"). The walk above runs each koan's SQL out of the file's TEXT, so a koans file that does
        // not compile would still pass it.
        given:
        def config = new CompilerConfiguration()
        config.classpathList = ["src/koans/groovy"]
        def loader = new GroovyClassLoader(getClass().classLoader, config)

        when:
        def koans = loader.parseClass(koansSource(), "StringFunctionsAndRegexKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._40.StringFunctionsAndRegexKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: thirteen koans, its three names, three predictions, a whole one last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 13
        titles[0] == "LIKE: the sales staff"
        titles[1] == "predict: one character with _"
        titles[2] == "ESCAPE: an underscore that means an underscore"
        titles.findAll { it.startsWith("predict:") } == [titles[1], titles[5], titles[10]]
        checkSql(titles[12]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 99   Col : 32") and animFill (ANSWER 'Sales%') hard-code koan 1's blank.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[98] == '            WHERE "Title" LIKE ___'
        lines[98].indexOf("___") == 31
    }

    // --- 12. THE ARTICLE'S OWN FIGURES (its keep blocks, the data model notes and the cheat sheet) -----------------

    @Unroll
    def "[#engine] article, call-list: 13 phone shapes, the four biggest 28, 25, 19, 14"() {
        given:
        def rows = sqlFor(engine).rows(script("phone-shapes")).collect { [it.Shape, it.Phones as int] }

        expect:
        rows.size() == 13
        rows.take(4) == [["999 9999", 28], ["+99-9999999", 25], ["(99) 999-9999", 19], ["+99 999 9999", 14]]
        rows[4][1] < 14
        rows.sum { it[1] } == 120

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article, underscore: the other four bracket numbers; two OR'd LIKEs find 22 of the 23"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows(script("bracket-phones-other-codes")).collect { [it.CompanyName, it.Country, it.Phone] } ==
                [["Baltic Market", "USA", "(1) 173-9980"], ["Baltic Kitchen", "Portugal", "(351) 453-5579"],
                 ["Coastal Stores", "Ireland", "(353) 448-6691"], ["Quayside Grocers", "Portugal", "(351) 907-9669"]]
        (db.firstRow('''SELECT count(*) AS n FROM "Customers" WHERE "Phone" LIKE '(__) %' OR "Phone" LIKE '(___) %' ''').n as int) == 22

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article, escape: '%%%' matches all 526 notes, a real percent sign none"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow('''SELECT count(*) AS n FROM "Orders" WHERE "DeliveryNotes" LIKE '%%%' ''').n as int) == 526
        (db.firstRow('''SELECT count(*) AS n FROM "Orders" WHERE "DeliveryNotes" LIKE '%!%%' ESCAPE '!' ''').n as int) == 0

        where:
        engine << ENGINES
    }

    def "article, escape: with no ESCAPE written, PostgreSQL takes the backslash as the escape and DuckDB does not; with ESCAPE both agree"() {
        given:
        def q = "SELECT 'a_b' LIKE 'a\\_b' AS r"
        def withEscape = "SELECT 'a_b' LIKE 'a\\_b' ESCAPE '\\' AS r"

        expect:
        sqlFor("postgres").firstRow(q).r == true
        sqlFor("duckdb").firstRow(q).r == false
        sqlFor("postgres").firstRow(withEscape).r == true
        sqlFor("duckdb").firstRow(withEscape).r == true
    }

    @Unroll
    def "[#engine] article, digits: 120 different phones as written, and still 120 as digits"() {
        expect:
        sqlFor(engine).firstRow('''SELECT COUNT(DISTINCT "Phone") AS w,
                                          COUNT(DISTINCT regexp_replace("Phone", '[^0-9]', '', 'g')) AS d FROM "Customers"''')
                .with { [it.w as int, it.d as int] } == [120, 120]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article, city-count: ten countries have more spellings than cities"() {
        given:
        def rows = sqlFor(engine).rows(script("cities-split-per-country"))
                .collect { [it.Country, it["As written"] as int, it.Cleaned as int] }

        expect:
        rows == [["Argentina", 3, 2], ["Canada", 3, 2], ["Denmark", 3, 2], ["Finland", 5, 2], ["Germany", 5, 4],
                 ["Netherlands", 3, 2], ["Norway", 3, 2], ["Portugal", 3, 2], ["Spain", 4, 3], ["Sweden", 4, 2]]
        rows.sum { it[1] - it[2] } == 13

        where:
        engine << ENGINES
    }

    def "article, city-count: DuckDB sorts 'Munich' before 'munich', PostgreSQL does not"() {
        given:
        def q = '''SELECT c FROM (VALUES ('munich'), ('Munich')) AS t(c) ORDER BY c'''

        expect:
        sqlFor("duckdb").rows(q)*.c == ["Munich", "munich"]
        sqlFor("postgres").rows(q)*.c == ["munich", "Munich"]
    }

    @Unroll
    def "[#engine] article, leave-notes: 526 notes = 65 that say leave + 461 that do not"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow('''SELECT count(*) AS n FROM "Orders" WHERE lower("DeliveryNotes") NOT LIKE '%leave%' ''').n as int) == 461

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article, names: 5 contact names all in small letters, 4 all in capitals"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow('''SELECT count(*) AS n FROM "Customers"
                        WHERE "ContactName" = lower("ContactName") AND "ContactName" <> upper("ContactName")''').n as int) == 5
        (db.firstRow('''SELECT count(*) AS n FROM "Customers"
                        WHERE "ContactName" = upper("ContactName") AND "ContactName" <> lower("ContactName")''').n as int) == 4

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article, label: COALESCE around the region piece gives 120 labels; CONCAT_WS's first three"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow(script("mailing-labels-coalesce")).Labels as int) == 120
        db.rows(script("mailing-labels-concat-ws-first-three")).collect { [it.CompanyName, it.Label] } ==
                [["Alpine Stores", "181 Garden Walk, Cork, W73 E2T4"], ["Alpine Provisions", "205 Mill Lane, Guadalajara, 27594"],
                 ["Alpine Kitchen", "51 Mill Lane, Madrid, 21808"]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article, data model: the columns it draws exist; Region NULL for 105 of the 120 customers"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.rows('''SELECT "CustomerID", "CompanyName", "ContactName", "Address", "City", "Region", "PostalCode", "Country", "Phone"
                   FROM "Customers" LIMIT 1''').size() == 1
        db.rows('''SELECT "OrderID", "CustomerID", "DeliveryNotes" FROM "Orders" LIMIT 1''').size() == 1
        db.rows('''SELECT "ProductID", "ProductName", "QuantityPerUnit" FROM "Products" LIMIT 1''').size() == 1
        (db.firstRow('''SELECT count(*) AS n FROM "Customers" WHERE "Region" IS NULL''').n as int) == 105

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article, pack-cast: '9' > '10' as text, not as numbers"() {
        expect:
        sqlFor(engine).firstRow('''SELECT '9' > '10' AS t, CAST('9' AS INTEGER) > CAST('10' AS INTEGER) AS n''')
                .with { [it.t, it.n] } == [true, false]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article, the cheat sheet: every value it shows"() {
        given:
        def db = sqlFor(engine)
        def one = { String q -> db.firstRow(q).values().toList()[0] }

        expect:
        one("SELECT lower('TAMPERE')") == "tampere"
        one("SELECT upper('tampere')") == "TAMPERE"
        one("SELECT trim(' Tampere ')") == "Tampere"
        one("SELECT replace('+31-7317358', '-', ' ')") == "+31 7317358"
        (one("SELECT length('Paula Rossi')") as int) == 11
        one("SELECT substring('+31-7317358', 2, 2)") == "31"
        one("SELECT left('+31-7317358', 3)") == "+31"
        one("SELECT right('+31-7317358', 7)") == "7317358"
        (one("SELECT strpos('+31-7317358', '-')") as int) == 4
        one("SELECT split_part('24 - 12 oz bottles', ' ', 1)") == "24"
        one("SELECT regexp_replace('(31) 397-7415', '[^0-9]', '', 'g')") == "313977415"
        one("SELECT CONCAT_WS(', ', 'Cork', NULL, 'W73 E2T4')") == "Cork, W73 E2T4"
        (one("SELECT CAST('48' AS INTEGER)") as int) == 48
        one("SELECT 'O''Brien'") == "O'Brien"
        dec(one("SELECT ROUND(12.345, 2)")) == new BigDecimal("12.35")
        one("SELECT 'Cork' || ', ' || NULL") == null
        db.rows('''SELECT STRING_AGG(c, ', ' ORDER BY c) AS s FROM (VALUES ('Oslo'), ('Bergen')) AS t(c)''')*.s == ["Bergen, Oslo"]
        db.rows('''SELECT count(*) AS n FROM "Customers" WHERE "Phone" LIKE '+31%' ''')*.n.collect { it as int } == [3]

        where:
        engine << ENGINES
    }

    // --- 13. THE SHORT (learnsql-series2-40-short-strings) ---------------------------------------------------------

    @Unroll
    def "[#engine] the Short's three WHEREs: = 'Tampere' finds 1, lower() finds 2, lower(trim()) finds all 3"() {
        // shorts/learnsql-series2-40-short-strings/index.tsx draws ROWS (the city as typed, CustomerID order), FOUND
        // (which rows each WHERE finds) and Q_WHERE (the three WHERE lines), and the rule beat's 'tampere'.
        given:
        def db = sqlFor(engine)
        // plain concatenation, not a GString: Groovy Sql would send ${where} as a bind parameter
        def found = { String where -> db.rows('SELECT "CompanyName" AS n FROM "Customers" ' + where + ' ORDER BY "CustomerID"')*.n }

        expect: "the three customers, the city as typed, CustomerID order"
        db.rows('''SELECT "CompanyName" AS n, "City" AS c, "Country" AS k FROM "Customers"
                   WHERE lower(trim("City")) = 'tampere' ORDER BY "CustomerID"''').collect { [it.n, it.c, it.k] } ==
                [["Coastal Grocers", "TAMPERE", "Finland"], ["Olive Pantry", "Tampere", "Finland"], ["Yarrow Pantry", "Tampere ", "Finland"]]

        and: "each WHERE the Short draws, and the rows it finds"
        found('''WHERE "City" = 'Tampere' ''') == ["Olive Pantry"]
        found('''WHERE lower("City") = 'tampere' ''') == ["Coastal Grocers", "Olive Pantry"]
        found('''WHERE lower(trim("City")) = 'tampere' ''') == ["Coastal Grocers", "Olive Pantry", "Yarrow Pantry"]

        and: "each spelling, cleaned, is the rule beat's 'tampere'"
        ["TAMPERE", "Tampere", "Tampere "].collect { db.rows("SELECT lower(trim('" + it + "')) AS t".toString())[0].t } == ["tampere"] * 3

        where:
        engine << ENGINES
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/40-string-functions-and-regex/scripts/${name}.sql").text
    }

    /** Run a statement the engine should refuse; its SQLSTATE and message, or null if it ran. */
    private Map refusal(String engine, String q) {
        try {
            sqlFor(engine).rows(q)
            return null
        } catch (SQLException e) {
            return [state: e.SQLState, message: e.message]
        }
    }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_40/StringFunctionsAndRegexKoans.groovy").text
    }

    private static String koanBody(String title) {
        def src = koansSource()
        int at = src.indexOf('def "' + title + '"()')
        assert at >= 0: "no koan titled '${title}' in the koans file — it was renamed or removed"
        int next = src.indexOf('\n    def "', at + 1)
        next < 0 ? src.substring(at) : src.substring(at, next)
    }

    /** shouldReturn's two halves: the expected value as written, and the SQL the learner fills. */
    private static List<String> shouldReturnParts(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn[\s(]\s*(.*?)\s*,\s*'''(.*?)'''/)
        assert m.find(): "koan '${title}' has no shouldReturn …, '''…'''"
        [m.group(1), m.group(2)]
    }

    private static String checkSql(String title) { shouldReturnParts(title)[1] }

    /** The queries a prediction koan runs for you, in order: rows('''…''')[0]. */
    private static List<String> givenQueries(String title) {
        (koanBody(title) =~ /(?s)(?:firstCell|rows)\('''(.*?)'''\)/).collect { it[1] }
    }

    /** Replace each blank outside a // comment line with the next answer. */
    private static String fill(String text, List<String> answers) {
        def out = new StringBuilder()
        int k = 0
        text.split("\n", -1).eachWithIndex { line, i ->
            if (i) out << "\n"
            if (line.trim().startsWith("//")) { out << line; return }
            while (line.contains("___")) {
                assert k < answers.size(): "more blanks than answers"
                int at = line.indexOf("___")
                line = line.substring(0, at) + answers[k++] + line.substring(at + 3)
            }
            out << line
        }
        assert k == answers.size(): "${answers.size()} answers for ${k} blanks"
        out.toString()
    }

    /**
     * Walk the thirteen koans in order, the way @Stepwise does. Returns the koans that did not return what
     * they claim (empty = all green). A prediction koan's given queries are run and their cells compared
     * with the answers; every other koan's blank is filled and its result compared with shouldReturn's:
     * a row list as a row list, a single value (shouldReturn 11, '''…''') against the first cell.
     */
    private List<String> walkKoans(String engine, Sql sql) {
        def failures = []
        ANSWERS.each { title, answers ->
            if (title.startsWith("predict:")) {
                def actual = givenQueries(title).collectMany { q -> cellsOf(sql, q) }.collect { it instanceof Number ? dec(it).toPlainString() : String.valueOf(it) }
                if (actual != answers) failures << "${title}: ${actual} vs ${answers}".toString()
                return
            }
            String filled = fill(checkSql(title), answers)
            def expected = Eval.me(shouldReturnParts(title)[0])
            def got = sql.rows(filled).collect { r -> r.values().toList() }
            if (!(expected instanceof List)) {
                got = got ? got[0][0] : null
                if (engine == "duckdb" && got != expected) failures << "${title} [KoanBase ==]: ${got} vs ${expected}".toString()
                if (plain(got) != plain(expected)) failures << "${title}: ${got} vs ${expected}".toString()
                return
            }
            if (engine == "duckdb" && got != expected) failures << "${title} [KoanBase ==]: ${got} vs ${expected}".toString()
            if (norm(got) != norm(expected)) failures << "${title}: ${norm(got)} vs ${norm(expected)}".toString()
        }
        failures
    }

    /** The first row's cells, by position. */
    private static List cellsOf(Sql sql, String q) {
        List out = null
        sql.eachRow(q) { r -> if (out == null) out = (1..r.getMetaData().columnCount).collect { i -> r.getObject(i) } }
        out
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s240-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "LIKE: the sales staff"                                   : ["'Sales%'"],
            "predict: one character with _"                           : ["28", "14", "0"],
            "ESCAPE: an underscore that means an underscore"          : ["'10!_off'"],
            "regexp_replace: the shippers' phones as digits"          : ["'[^0-9]'"],
            "lower and trim: the orders shipped to Seville"           : ['lower(trim("ShipCity"))'],
            "predict: how many cities Spain ships to"                 : ["4", "4", "3"],
            "case-insensitive search: the sweet categories"           : ['lower("Description") LIKE \'%sweet%\''],
            "replace: one space in the call-ahead names"              : ["replace(\"Name\", '  ', ' ')"],
            "CONCAT_WS: supplier labels with an empty Region"         : ["CONCAT_WS(', ', \"Address\", \"City\", \"Region\", \"Country\")"],
            "split_part: the team leaders' areas"                     : ["trim(split_part(\"Title\", ',', 2))"],
            "predict: numbers kept as text"                           : ["5", "48", "10", "5"],
            "STRING_AGG: each region's territories on one line"       : ["STRING_AGG(t.\"TerritoryDescription\", ', ' ORDER BY t.\"TerritoryDescription\")"],
            "write the whole thing: the Nordic ship cities, cleaned"  : ['''SELECT "ShipCountry",
                   STRING_AGG(DISTINCT lower(trim("ShipCity")), ', '
                              ORDER BY lower(trim("ShipCity"))) AS "Cities"
            FROM "Orders"
            WHERE "ShipCountry" IN ('Denmark', 'Finland', 'Norway', 'Sweden')
            GROUP BY "ShipCountry"
            ORDER BY "ShipCountry"'''],
    ]

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
