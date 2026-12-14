# D01 — Industrial Districts: implementation backlog
2026-12-14. See [specification](D01-industrial-districts.md). Status of all rows: planned, not yet verified/implemented. Each row is a bounded engineering iteration or split further if necessary; estimates not calendar commitments. Codex should use actual branch HEAD and existing code; v0.1 completion is the gate for v0.2 implementation. Independent domain work may be prepared only if it does not conflict with v0.1. Prioritize dependencies; IDs are stable work-item IDs, not GitHub issue numbers.

| ID | Depends on | Task | Acceptance |
|---|---|---|---|
| DIS-001a | — | Domain district entity, UUID/name/type/limits | Unit tests create, rename, delete, cap, duplicate ID; no world writes |
| DIS-001b | DIS-001a | District membership and host/face identity | Exactly one district/endpoint; move explicit; removal leaves network intact |
| DIS-003a | DIS-001b | Versioned persistence codec and migration | Read v1 fixture losslessly; v2 roundtrip; corrupt/future fail closed |
| DIS-003b | DIS-003a | WorldSavedData integration/restart | Dedicated save/restore; unformed/unloaded members offline; no duplicate identity |
| DIS-004a | DIS-001b | ACL service and permission ports | Owner/Engineer/Operator/Viewer policy tests; deny unknown; owner-only fallback |
| DIS-004b | DIS-004a | Wire existing Forge protection checks | Fake-player denied mutation/read, no side effects |
| DIS-002a | DIS-001b,DIS-004a | Manual tool assignment and terminal single selection | Server verifies root/owner/reachability; cooldown; explicit move |
| DIS-002b | DIS-002a | Cuboid index and territory candidate preview | Bounded registered-member traversal; overlap/offline/foreign tests; no chunk loads |
| DIS-002c | DIS-002b | Bulk assignment protocol | Revision checked; cap 32; per-item reject reason; stale preview tests |
| NET-005a | DIS-003a | Tier descriptor MK I/MK II limits | Retain 29300 and MK I exact behavior; 128/1024/4/8 MK II cap tests |
| NET-005b | NET-005a | MK II MTE registration and GT EU | 512V 1A, 32768 EU, 64EU/t; actual dedicated fixture; collision fails closed |
| NET-005c | NET-005b,DIS-003b | Safe root upgrade/membership transfer | One authoritative root; resource/UUID preservation; failure rollback; no EU dupes |
| NET-006a | NET-005a,DIS-004a | Router federation graph | 4 roots; cycle/duplicate path/owner/dimension/cap tests; no capacity gain |
| NET-006b | NET-006a | Physical router registry/connection | Loaded authorized route; disconnect partitions; local telemetry survives |
| DIS-005a | DIS-003b,DIS-004b | District Controller MV block and binding | One MV district; placement/removal/restart; no free registration |
| CTRL-001a | DIS-004a | Control lease and safe command domain | Manual stop priority; stale forbids enable; duplicate host rejected; audit |
| CTRL-001b | CTRL-001a | Pinned GT Control Cover integration | Actual supported GT host safe stop; independent disabled state preserved; fail closed enable |
| CTRL-002a | CTRL-001a | Rule DAG and hysteresis evaluator | Reject cycles/>16 nodes; threshold/debounce/dwell tests; no stale writes |
| CTRL-002b | CTRL-002a,CTRL-001b | Bounded scheduler and schedules | Tick-based/no catch-up; 8/32 rules; 2/root/32 global actions; fairness |
| MON-001a | DIS-004a | Inventory/tank read adapter | No extraction; 64 slots/16 tanks per step; key/unit provenance and ACL tests |
| MON-002a | MON-001a | Energy metric adapter | Stored EU vs EU/t distinct; measured vs estimated/unsupported tested |
| MON-004a | MON-001a | Recipe execution event adapter audit | At least one pinned GT supported family; count true consumed/produced only; unsupported matrix |
| MON-004b | MON-004a | Event capture and net-flow sampler | Duplicate events/cover faces not double counted; no active-flag inference |
| HIS-001a | MON-004b | Rolling and lifetime aggregation domain | 120 min,168h,365d; weighted averages/coverage/unknown windows; key cap |
| HIS-001b | HIS-001a,DIS-003b | Bounded persistent metric history | Restart, interrupted save, oversized data and material overflow tests |
| HIS-002a | HIS-001a | Bottleneck evaluator and line model | 3 windows,80% coverage; starvation/blockage/throughput/power examples; no unsupported claims |
| MON-003a | CTRL-002a,HIS-001a | Alarm domain/state machine | Dwell/hysteresis/cooldown, ack, 256 events cap; one alert per open event |
| MON-003b | MON-003a | Alarm module registration and notification | Local opt-in sound, no chat spam; correct stale alarm state |
| GUI-002a | DIS-002a,NET-005a | SCADA overview and district device table | 16/page; ACL, filtering, loaded and stale states; MK I compatibility |
| GUI-002b | GUI-002a,DIS-002c | Territory and bulk assignment editor | Preview conflicts, explicit confirm; permission/race tests |
| GUI-002c | GUI-002a,CTRL-002b | Rule editor and emergency stop | Visual bounded DAG, reject malformed packets; no direct client world writes |
| GUI-002d | GUI-002a,HIS-002a,MON-003a | Trends, bottlenecks, alarms | 120 points max; gaps, units, confidence; no sensitive info leakage |
| GUI-003a | GUI-002a,MON-002a | Physical Industrial Display | Bound metric, explicit aggregate public opt-in; stale/permissions; >=20t refresh |
| MAT-001a | — | Check actual GTNH material API and alloy process | Document exact ingredient refs, mixer/EBF coil tier, balance; no missing-input fallback |
| MAT-001b | MAT-001a | Alloy forms and recipes | 4 dust units in/out; ingot/plate/rod/frame/casing chain, NEI and lower-tier deny |
| MAT-001c | MAT-001b | Mainboard and Sensor Array I/II | Actual GT assembler tests and unique matches; verify all tier gates |
| MAT-001d | MAT-001c | D01 device and module recipes | Every output registered; no v0.1 recipe change; selectors only where needed |
| ART-001 | MAT-001c | Original sprites and EN/RU/DE strings | All registry output icons, GUI keys, license provenance, client atlas check |
| MB-001a | MAT-001d | StructureLib base pattern and validation | 5x3x5 layers; rotated variants; exact hatches; no force load |
| MB-001b | MB-001a,NET-006b | Center power and mandatory HV management gate | 32 EU/t, 16/bay, local telemetry on unform; reject multi-district control |
| MB-001c | MB-001b | Expandable rear bays | 0–3 bays, exact socket rules, invalid/removed module behavior; no quota boost |
| BQ-002a | DIS-005a,CTRL-001b,MB-001b | D01 quest catalog and retrievals | Stable UUIDs, EN/RU/DE, branch prerequisites, no original overwrites |
| BQ-002b | BQ-002a,GUI-002d | Real event tasks and rewards | Owner/team events only; restart and one-time rewards; no manual detect |
| QA-002a | NET-005c,DIS-003b | Upgrade/migration and multiplayer suite | v0.1 backup fixture, roles/protection, dedicated join, cross-owner reject |
| QA-002b | NET-006b,CTRL-002b,HIS-001b | Load and failure testing | 128 endpoints×4 roots,1024 cables, bounded scheduler, real profile; unload/power/reconnect |
| QA-002c | MAT-001d,MB-001c,BQ-002b,GUI-003a,QA-002a,QA-002b,ART-001 | Full-pack release gate | GTNH 2.9.0 + GTNL, actual Survival and physical EU, client/dedicated, all tests; no release before verified |

## Execution policy
One writer per branch. Read AGENTS.md and current handoff; do not start a conflicting writer. For each item: implement source, tests, localization and docs where relevant, verify clean build and actual runtime where needed, report SHA and evidence; distinguish planned, implemented, compiled, dev-tested, full-pack verified. Blocked items state exact failing command/API and alternative. No silent scope reduction, no bypass original progression or test gates. D01 decisions approved; recipe quantities, MTE IDs, profile thresholds, exact StructureLib layout are design-lead defaults subject to validation. Use one GitHub tracker issue with stable IDs rather than treating this file as proof of completion. Close tracker only after QA-002c and review.
