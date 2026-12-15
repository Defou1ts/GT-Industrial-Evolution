# Changelog
## 0.1.0-prealpha.4 (experimental branch)
- GTNH Gradle and separate Forge CI; runner uses Java 25 for GTNHGradle 2.0.20.
- Forge registration of three prototype items and a passive cable.
- Owner-scoped read-only GregTech diagnostic tool.
- EN/RU/DE item and diagnostic localization.
- Lossless import of all 62 original quest drafts; generator and separate questbook CI.
- Domain tests continue independently; JUnit adapter executes both existing suites in Gradle.
- DEV-001b applied GTNH Spotless to the committed sources and replaced automatic CI formatting with a strict check before packaging.
- NET-002a registers Industrial Controller MK I as a GregTech MV machine at ID 29300 with EN/RU/DE names.
- NET-002b connects GT input and persistence to the network power model (128 V, 1 A, 8192 EU, 16 EU/t). Added an opt-in dedicated test and cleared stale power on controller unload.
- Development launches now stage Forge mappings automatically for CoFHCore and NEI. Fresh development servers default to loopback.
- NET-003a adds non-ticking data cables with owner UUID, node UUID and reciprocal ports. The dedicated test covers explicit binding, split/rejoin and cold restart.
- NET-003b connects the Configuration Tool to server-authorized cable binding and unbinding. Added EN/RU/DE feedback, chunk unload checks and a shared traversal budget of 32 conductors per controller tick.
- NET-004a registers the LV Monitoring Cover in GregTech. Server-side readings require a loaded machine, the owner and the installed sensor UUID on the requested face. Added EN/RU/DE names and a dedicated machine test.
- NET-004b connects individual sensor faces to live cable paths via the GT side grid. Powered controllers share a bounded round-robin queue. Stale values and failed reads no longer expose old samples. Added EN/RU/DE feedback.
- DATA-001a stores declared MV network members and owners in versioned WorldSavedData. Duplicate UUIDs, occupied faces and malformed or unsupported registries fail closed. Members start offline on load.
- DATA-001b automatically verifies declared cables and monitoring covers after restart or chunk reload. Recovery is bounded separately from telemetry. Missing chunks, changed ports and foreign hosts stay offline. Pre-registry v1 identities require explicit binding by the owner.
- GUI-001a adds the Industrial Terminal MK I. Bind it with the Configuration Tool to view owner-only, read-only pages of 16 sensors in EN/RU/DE. The server checks range, access and live links and hides unavailable EU values. Declared terminals rejoin after reload.
- GUI-001b adds server-side coordinate search and state filters across all 32 sensors, status hints in EN/RU/DE and a warning that hides readings after five seconds without updates. Rapid edits share one outstanding request.
- CONTENT-001a adds four LV and three MV Assembler recipes. Select circuit 11 for the Monitoring Cover and 12 for the Configuration Tool. Both settings are reusable. The dedicated smoke test now exercises actual GT assemblers.
- CONTENT-001b adds ten original sprites for all seven network outputs, including installed covers and active and idle controller faces. Removed the prototype suffix from the cable and tool names in EN/RU/DE. Added resource and translation tests. See [art provenance](docs/forge-integration.md#content-001b).
- QUEST-001a pins all 62 original quest UUIDs and maps seven network retrievals to real stacks. Fixed the controller icon and target to use GT machine metadata 29300. Added BQ UUID translations for EN/RU/DE, questbook CI regression tests and a dedicated import test in a separate database.
- QUEST-001a adds the optional BetterQuesting task `gtie:controller_powered` and stages `network.power` in EN/RU/DE. Only a server-confirmed MK I debit after the owner's controller prerequisite counts. Manual checks give no credit.
- QUEST-001a adds `network.connect` in EN/RU/DE. A fresh reading through a data cable advances the owner's task after all three prerequisites. The optional BQ adapter isolates failures per milestone. Added tests for split paths, wrong owners, replacement and rejoin.
- QUEST-001a stages `network.telemetry` in EN/RU/DE. The owner's terminal must show a running recipe and then an idle sample for the same sensor. Added coverage for hidden rows, stalled machines, permissions and a real MV macerator cycle.
- QUEST-001a adds `network.diagnose` in EN/RU/DE. Show a real cable split on the owner's terminal, then recover a fresh reading from the same loaded sensor. Added checks for hidden rows, replacement cables, chunk unloads and unauthorized claims.
- QUEST-001a stages the twelfth network quest, `network.expand`, in EN/RU/DE. Eight distinct machines must report to the same powered MK I. Extra covers on a machine and cached readings from a former owner cannot earn credit.
- QUEST-001b generates the localized Eyes of Industry line and adds opt-in `quest-save` and `quest-restore` checks. A disposable server world preserves seven completions and unlocks telemetry after a fresh connection and terminal retrieval. No automatic installation.
- QUEST-001b tests an append to a copy of a populated BetterQuesting world. It checks line order, duplicate imports, conflicting IDs and preservation of completed and partial progress for two test players across restart.
- QUEST-001b adds `quest-party` and `quest-party-restore` tests. BQ can share the power quest while the machine owner's task credit and controller permissions stay personal. A read-only check verifies both profiles after restart.
- QUEST-001b checks invitation revocation, joining, leaving, rejoining and claim state across restart. BQ 3.8.92 can reopen eligibility after a solo claim is reset on joining. GTIE staging and test import reject rewards until one-time delivery is safe.
- QUEST-001b adds a test-only player receipt for one synthetic paper reward. Dedicated checks cover inventory capacity, party reset, repeated requests, player file reload, restart, respawn and independent claims by two profiles. Gameplay quests remain reward-free.
- QUEST-001b tests interrupted grants before and after inventory insertion. A separate world journal blocks duplicate paper on retry, restart and player-only rollback. Uncertain grants remain locked. The experiment does not enable payouts in the network chapter.
- QUEST-001b checks telemetry from a covered MV macerator in the owner's restored terminal with the registered BetterQuesting listener. A third launch and a read-only snapshot check verify ten owner completions, unchanged timestamps and no foreign task credit.
- QUEST-001b adds dedicated repair and reload tests. The owner's terminal must show a broken cable route and the same sensor must report again before BetterQuesting credits diagnosis. The control and repair saves retain ten and eleven completions respectively.
- Full-pack Survival progression, historical saves, further milestones, live multiplayer and one-time reward protection remain pending.

## 0.1.0-prealpha.3
- Industrial network and milestone ledger, domain tests, design and CI.
