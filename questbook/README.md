# GTIE Questbook source
The complete original 62-quest catalog was migrated losslessly from prealpha.3: the source rows are split across four ordered pipe-delimited TSV files under parts/. The chapter index and original UUID namespace are retained. The four parts' Git blob hashes were compared with the archive before committing.

Columns: key | tier | prerequisite keys (comma-separated) | item/event objective | EN title | EN description | RU title | RU description | DE title | DE description.

Run `python3 -m unittest discover -s tools` and `python3 tools/build_questbook.py` from the repository root. The generator checks the graph and the 62 original key/UUID pairs against [ids.tsv](ids.tsv). Keep this snapshot independent of generation. Editing translations or moving a row between source files must preserve its UUID.

The JSON catalog, three full language files and HTML preview cover all drafts. Seven network retrievals and the server-verified `network.power`, `network.connect`, `network.telemetry`, `network.diagnose` and `network.expand` events appear in `generated/bq-staging/` with corresponding UUID translations in `generated/bq-lang/`. The [network line](../docs/questbook.md#quest-001b) in `generated/bq-lines/` arranges those twelve quests. Its title and tier share the staged language files. A stale quest or line JSON fragment stops generation. Inspect it and move it aside before retrying. See the [mapping and import limits](../docs/questbook.md) and [dedicated test](../docs/qa.md#betterquesting-tasks). Never install staging files over a quest database.
