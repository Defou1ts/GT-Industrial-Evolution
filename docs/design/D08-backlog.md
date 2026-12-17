# D08 · Codex implementation queue

Future science milestone under [GDD §8](../GDD-1.0.md). [Design](D08-scientific-research.md) · [Catalog](D08-programs.md). This queue does not replace the current MV handoff. Dependencies below are local task numbers. Also require the corresponding integrated D01–D07 or later adapters before live tests. Use deterministic fixtures for isolated domain checks. Report missing integrations explicitly.

First deliver 01–08 as a single guided LV method with a versioned local receipt. Migrate that receipt into the shared submission ledger in 12. Then build the shared archive and discipline labs. Defer 29 until D09 and D10 inputs are proven. Every task needs automated positive and negative tests, exact command results and a reviewed diff. No player QA dependency.

| Task | Deliverable | Needs | Acceptance |
|---|---|---|---|
| D08-01 | Instrument boundary | — | Prove consumed EU and completion counters on one pinned LV host, reject unsupported hosts |
| D08-02 | Observation record | — | Round-trip IDs, units, provenance and team ownership through save/load |
| D08-03 | Run windows | 01,02 | Split idle and active ticks, reject interrupted or mixed recipe windows |
| D08-04 | A/B metrics | 03 | Verify 800 EU per unit in both cases, 6 versus 12 units/min and zero-output guard |
| D08-05 | Guided protocol | 04 | Enforce ordered steps and independent confirmation, tie allowed |
| D08-06 | Physical LV meter | 01,05 | Survival craft and attach without district or IPU, check ACL |
| D08-07 | Comparison panel | 06 | Display both rates, boundary, retry reason and comparison reward |
| D08-08 | LV regression | 07 | Replay fixture on dedicated and client with save, unload and restart |
| D08-09 | Program registry | 02 | Validate stable IDs, tier, AND/OR, missing references and cycles |
| D08-10 | Archive | 02 | Sync offline notebook once, enforce team read and revocation |
| D08-11 | Evidence matcher | 10 | Reject incompatible units, signatures, overlapping periods and derived duplicates |
| D08-12 | Submission ledger | 05,09,11 | Redeem fresh confirmation once even under concurrent submission |
| D08-13 | Laboratory scheduler | 09,10 | Run separate discipline queues against shared archive under tick limits |
| D08-14 | Paid computation | 13 | Accumulate partial D04 service and time, no unpaid completion |
| D08-15 | Sample accounting | 13 | Debit destructive samples once, recover after crash without duplication |
| D08-16 | District telemetry | 03,11 | Bind D01 source incarnation and reject a replaced sensor |
| D08-17 | Lot adapter | 11,15 | Read D07 journal and grade, deny invented provenance from merged stacks |
| D08-18 | Thermal adapter | 11,16 | Include stored energy changes and reject incomplete balances |
| D08-19 | Model validation | 14,18 | Exclude training data, require two independent holdouts and invalidate drift |
| D08-20 | Repeat substitution | 12,19 | Enforce half cap and real baseline per setting, block simulated confirmation |
| D08-21 | Robot adapter | 11,14 | Compare matched D05 trips and preserve safe return charge |
| D08-22 | Uncertainty ledger | 12,15 | Persist rolls before reveal, invalid trials never roll |
| D08-23 | Diagnosis | 22 | Require verified correction, bound repeated misses and prevent duplicate bonuses |
| D08-24 | Method mastery | 12 | Require manual guided success per revision before replay |
| D08-25 | Bounded planner | 14,24 | Enforce allowed ranges, budgets and stop reasons with deterministic ties |
| D08-26 | Materials rewards | 17,23 | Test blank, drive and dielectric effects with D07 baseline still accessible |
| D08-27 | Operations rewards | 16,18,20,21,25 | Exercise meter, heat, twin, dispatch, planner and fleet end to end |
| D08-28 | Native adapters | 09,15 | Check original research and costs, disable unavailable integrations safely |
| D08-29 | Optional bridges | 17,23,28 | Verify resonance and living prerequisites without circular unlocks |
| D08-30 | Research UI | 07,13,23,25 | Show lineage, diagnosis, queue and remaining caps with EN/RU/DE coverage |
| D08-31 | Quest events | 12,30 | Verify real completion once, preserve existing BQ IDs and prevent reward replay |
| D08-32 | Release suite | 08,26,27,29,31 | Run domain, CI, client, dedicated, ACL, migration, load and conservation gates |
