# DataZeus

**Master everything data — by *doing* it.** → Become a Data Zeus.

Free, hands-on data courses where you write the queries yourself. Every lesson is a written
article, a video, and a set of **koans** — runnable exercises with a blank to fill in, that go
green when you get it right.

## The best hands on way to learn SQL and many other data topics

<a href="https://datapallas.com/docs/learn-data" target="_blank">Start Learning Data →</a>

<a href="https://datapallas.com/docs/learn-data#learn-with-mnemosyne-ai-tutor" target="_blank">
  <img src=".github/learn-mnemosyne-sql-tutor.gif" alt="Finding Mnemo in action: Leo asks Mnemosyne which lesson his query comes from. He runs it (53 weekly rows), she asks for the same numbers per month, his first try fails because line 9 still groups by week, she explains why, he fixes it (12 monthly rows) and she congratulates him">
</a>

Stuck on a koan, or not sure what a query from an episode does? Ask **Mnemosyne**, the DataPallas
data tutor. She knows every lesson and koan — you write and run the SQL, she explains and reviews
it. Optional: the lessons and koans work without her.

Clone this repo and you have it all: the lessons, the sample data and the koans. The koans run on
DuckDB, a database in a single file, so there is no server to install and nothing to sign up for.
Everything runs on your own machine.

## News (Just Shipped)

<!-- Newest first, five at most. Add a line when you publish an episode; drop the oldest.
     The URL is https://datapallas.com/academy/<course>/<slug> and the title is the
     one in that course's curriculum.yaml — a wrong one here is a dead link in the most
     visible part of the page. -->
- **2026-12-08** — [Self-JOINs & Hierarchies — Relating Rows to Other Rows in the Same Table](https://datapallas.com/academy/learn-sql/self-joins-and-hierarchies)  ·  *Intermediate SQL*
- **2026-12-07** — [EXISTS & Correlated Subqueries — Questions About Each Row, and the NOT IN Trap](https://datapallas.com/academy/learn-sql/exists-and-correlated-subqueries)  ·  *Intermediate SQL*
- **2026-12-07** — [VIEWs, CREATE TABLE AS & Temp Tables — Save the Query, or Save Its Answer](https://datapallas.com/academy/learn-sql/views)  ·  *Intermediate SQL*
- **2026-12-04** — [CTEs (WITH) — Breaking a Long Query Into Named Steps](https://datapallas.com/academy/learn-sql/ctes)  ·  *Intermediate SQL*
- **2026-12-02** — [Multi-Table JOINs & Grain — When a Join Silently Drops or Multiplies Your Rows](https://datapallas.com/academy/learn-sql/multi-table-joins-duplicate-rows)  ·  *Intermediate SQL*

⭐ **Star this repo** so you don't miss new lessons.

## How a lesson works

**1. Watch it, or read it — whichever you prefer.** Every episode ships as both a video and a
written article covering the same ground. Some people learn better watching, some by reading.
Take either. Take both.

**2. Then do it yourself — this is the part that counts.** Every episode comes with **koans**:
runnable exercises with a blank to fill in. Most also ask you to type and run the queries
yourself in a SQL editor, against real tables with the kind of schema you actually meet at work
— customers, orders, products, employees, foreign keys and all — not three rows invented to
make the example tidy.

**3. Nothing to configure.** The sample data and the koan runner arrive with the clone, already
wired together. No connection strings to debug, no data to import, no
account to make. You open the file, fill the blank, run it.

## What a koan looks like

Open the file, replace the `___`, run it. That is the whole loop.

```groovy
// 2) Same shape, a different table. FROM decides WHICH table you read — fill in the
//    one holding the customers. Keep the double quotes; the lesson explains why.
def "the FROM decides which table you count"() {
    expect:
    shouldReturn 25, '''
        SELECT count(*) FROM ___
    '''
}
```

```
$ ./zeus.sh koans learnsql series1 _00

  Forging 'series1 _00 Start Here'

      You mastered 'count every order in the table' which expanded +1 your awareness.
      'the FROM decides which table you count' has damaged your karma.

  You have not yet reached enlightenment ...
      you haven't written the query yet - replace the ___ with SQL.
      it should return 25

  Please meditate on the following code:
      Your koans file is  StartHereKoans.groovy
      Its location is     /home/you/datazeus/tests/src/koans/groovy/datazeus/learnsql/series1/_00/StartHereKoans.groovy

      Fix line 70:
      70:   SELECT count(*) FROM ___

      your path thus far  [#....]  1 of 5 koans
```

Fix it, run again, and the next one turns red with its own hint. Keep going until:

```
  You have reached enlightenment.
  Every koan is green - 5 of 5. Well done.
```

You are never guessing a number. The koan runs **your** query against the real database and
tells you what it returned versus what it should have — so you debug SQL, not the exercise.

## What is in this repo

| | |
|---|---|
| `courses/` | per course, its roadmap (`curriculum.yaml`, the episodes in order); per episode, the written lesson with its flashcards and SQL. A `_todo-` file is the brief of a lesson not written yet ([CONTRIBUTING.md](CONTRIBUTING.md)) |
| `tests/src/koans/` | the koans, by course and episode (`_todo/` holds the ones not written yet) |
| `tests/src/verify/` | the specs that prove every answer, on **DuckDB and PostgreSQL both** |
| `datasets/` | Northwind — a production-like schema with the data to match, shared by every course |
| `zeus.sh` / `zeus.bat` | the runner — `zeus koans <course> <series> <episode>`, `zeus update`, `zeus help`. Needs Java 17 or newer |

## The courses

| Course | What you learn |
|---|---|
| **[Learn SQL](https://datapallas.com/academy/learn-sql)** | Query one table, then join two — `SELECT` through window functions, on five different databases |
| **Python for Data** · *Planned* <!-- https://datapallas.com/academy/learn-python --> | The half of the job SQL cannot do — read a file nobody cleaned, call an API, reshape it |
| **Java & Groovy for Data** · *Planned* <!-- https://datapallas.com/academy/learn-java-groovy --> | The data half of the job, in the language your company already runs |
| **Data Modeling** · *Planned* <!-- https://datapallas.com/academy/learn-data-modeling --> | Decide what the tables should be, before anyone writes a query against them |
| **Data Model Patterns** · *Planned* <!-- https://datapallas.com/academy/learn-data-model-patterns --> | The patterns under almost every business schema — Party and roles, effective dating, order to cash |
| **Schema Teardowns** · *Planned* <!-- https://datapallas.com/academy/learn-schema-teardowns --> | Read the schemas real teams actually shipped, and judge them against the patterns |
| **ETL & Data Pipelines** · *Planned* <!-- https://datapallas.com/academy/learn-etl-pipelines --> | Get data from where it is to where it is useful — repeatedly, without losing or duplicating a row |
| **Analytics Engineering with dbt** · *Planned* <!-- https://datapallas.com/academy/learn-dbt --> | Turn a folder of ad-hoc SELECTs into a version-controlled, tested, documented project |
| **Data Warehousing** · *Planned* <!-- https://datapallas.com/academy/learn-data-warehousing --> | Build the place the questions get answered fast — star schemas, columnar engines, cubes |
| **Data Ops** · *Planned* <!-- https://datapallas.com/academy/learn-data-ops --> | Keep it running — the terminal, PostgreSQL in production, and the job that dies at 3 a.m. |
| **BI & Data Visualization** · *Planned* <!-- https://datapallas.com/academy/learn-bi --> | Pick the right chart, agree what a metric means, and build a dashboard people act on |
| **AI for Data** · *Planned* <!-- https://datapallas.com/academy/learn-ai --> | Use AI on data you are responsible for — and be able to prove the answer is right |

**Hundreds of episodes planned across all courses.** Being straight with you about where
that stands: **Learn SQL is publishing now**, series by series — the rest is written as roadmaps and is
being turned into lessons one at a time. Star the repo and you will see them as they land.

## Get started

**[Install DataPallas, start CloudBeaver and run your first koans →](https://datapallas.com/docs/learn-data)**

A few minutes, once. Then you have a real database on your own machine and every lesson is
ready to run.

**Or, just the koans.** You need **git** and **Java 17 or newer**; the runner fetches its own build tool.

```bash
git clone https://github.com/flowkraft/datazeus
cd datazeus
./zeus.sh koans learnsql series1 _00      # Windows: zeus.bat koans learnsql series1 _00
```

The first run downloads what the koans need, so give it a minute; after that it is quick.
`zeus help` lists every command, and `zeus update` brings in new lessons while keeping the koans
you have already edited.

To type a lesson's queries yourself, open the DuckDB files in `datasets/` in any SQL editor that
reads DuckDB (`datasets/README.md` says which lesson uses which). Every figure a lesson shows is checked on
DuckDB and PostgreSQL both, so you get the same answers.

## Links

- **The courses, written out** — https://datapallas.com/academy
- **Setup guide** — https://datapallas.com/docs/learn-data
- **DataPallas** — everything you need to run the lessons, in one download:
  https://github.com/flowkraft/datapallas

Contributions welcome — see [CONTRIBUTING.md](CONTRIBUTING.md). Licensed under
[LICENSE](LICENSE).
