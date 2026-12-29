"""
╔══════════════════════════════════════════════════════════════════════════╗
║  PYTHON KOANS — Learn Python · Series 2 · 50
╚══════════════════════════════════════════════════════════════════════════╝

Project — A Reusable Reader With Typed Records, a Generator and Errors That Name the Row

TODO — NOT A KOAN YET. Lives under src/koans/_todo/, which the runner does not mount and zeus
does not see, so it cannot mislead anyone into thinking the exercise exists. MOVE IT into
src/koans/python/series2/_50/ when it is real.

    zeus.bat koans python series2 _50     (Windows)
    ./zeus.sh koans python series2 _50    (macOS/Linux)

── READ THESE FIRST ────────────────────────────────────────────────────
  courses/python/series2-intermediate-python/50-project-a-reusable-reader/_todo-50-project-a-reusable-reader.mdx
      THE KOANS: what each koan in this file asserts, and the figures behind it
  conftest.py                                   the ___ blank, fixtures, and the rules
  series1/_45/test_files_and_encodings.py       worked example: the messy-CSV dataset
  series3/_25/test_pandas_groupby_and_merge.py  worked example: the join fan-out counter

── THE RULES ───────────────────────────────────────────────────────────
 1. THE BLANK IS A DATA DECISION, NEVER A LANGUAGE FACT. Python Koans (gregmalcolm/python_koans)
    is a famous LANGUAGE tutorial, and a reader who has met it will expect
    `assert 1 + 1 == ___`. That is not what these are. Learn Python starts from zero, so Series
    1 and 2 do teach the language, but even there the blank is what the DATA did, on real
    Northwind Company rows typed into the code, never what the syntax means. If a blank can be
    answered from the docs instead of from the data, it is the wrong blank.
 2. NEVER ASSERT WALL-CLOCK TIME. Every performance lesson has a countable proxy that is also
    the lesson. If you think you need a stopwatch, you need a counter.
 3. ONE MECHANISM, only the assertion target changes: a value, a counter, captured output, or
    a process result. There is no second framework and there should never be one.
 4. Use the SAME Northwind Company numbers Learn SQL finds wherever the topic allows it.

THIS LESSON'S RUNGS: koan:author, koan:count:rows-held
DATASET: messy
"""

from conftest import ___  # noqa: F401


# TODO: koans, one per idea in the lesson, in the lesson's order.
#
#   value      def test_revenue_per_customer(nw_df):
#                  assert totals(nw_df("Orders"))["ALFKI"] == ___
#
#   counter    def test_one_query_not_a_thousand(counting):
#                  con = counting(); ...; assert con.queries == ___
#
#   rows held  def test_you_never_held_the_whole_file(sink):
#                  ...; assert sink.peak_held == ___
#
#   captured   def test_the_log_says_which_row_died(capsys):
#                  ...; out = capsys.readouterr().out; assert "4712" in out
#
#   process    def test_it_fails_loudly_without_config():
#                  code, out = run_tool("mytool"); assert code == ___
