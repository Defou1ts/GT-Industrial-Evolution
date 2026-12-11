# GTIE Questbook source
The complete original 62-quest catalog was migrated losslessly from prealpha.3: the source rows are split across four ordered pipe-delimited TSV files under parts/. The chapter index and original UUID namespace are retained. The four parts' Git blob hashes were compared with the archive before committing.

Columns: key | tier | prerequisite keys (comma-separated) | item/event objective | EN title | EN description | RU title | RU description | DE title | DE description.

Run python3 tools/build_questbook.py from the repository root to validate the graph and regenerate the JSON catalog, three language files, seven experimental retrieval fragments and standalone HTML preview. Do not install generated/bq-staging directly: registered item IDs, quest-line placement, BQ event tasks and runtime merge are not complete. Later tiers are design drafts, not released content.
