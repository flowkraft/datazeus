# messy/ — the defects are the lesson

Small CSVs committed as plain text. **Do not clean these.** Every problem in them is an episode,
and a helpful tidy-up deletes the exercise.

## orders-export.csv

The kind of file a colleague exports from a system nobody maintains and emails to you. Thirteen
rows and a header, and seven distinct problems — one per thing the track teaches. (Its line
endings are LF: the repo's `* text=auto eol=lf` stores every text file that way, so CRLF is not
one of them.)

| what is wrong | the Learn Python episode it belongs to |
|---|---|
| **Latin-1 encoded**, so reading it as UTF-8 raises at the `ä` of `Spezialitäten`, and a wrong guess (cp437) turns it into `SpezialitΣten` | files and encodings |
| **`;` delimiter**, not `,` — and one field *contains* a quoted `;` | files and encodings; cleaning and validation |
| **Two date formats**: `2026-07-04` and `04/07/2026` (is that July 4th or April 7th?) | dates and time zones |
| **Decimal comma** — `32,38` is not a thousands separator, but `1.140,51` uses both | text cleaning; missing data in pandas |
| **A missing value** (`Qty` blank) and **a missing date** | missing data in pandas; cleaning and validation |
| **A ragged row** — row 8 has one column too many | cleaning and validation |
| **A duplicate** of row 1: the same order again, only its note differs | cleaning and validation, and the pandas merge |

Both projects before the libraries meet all seven: the Series 1 project cleans it in plain
Python, and the Series 2 project reads it through a reusable reader that names the row that
broke.

Thirteen rows on purpose: small enough that a learner can open it in a text editor and *see*
each defect, which is what makes the fix feel earned rather than magical.

## Adding another

Keep it under ~100KB, keep it text, and write the defect table above for it. If the file needs
to be big to make its point, it belongs in `generated/` instead — see the parent README for
the three tiers and why.
