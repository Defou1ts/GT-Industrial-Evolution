# D05 · Codex backlog

[Design](D05-industrial-robotics.md) · [Starter catalog](D05-hardware.md)

33 planned tasks. RB-01–32 comprise robotics scope. RB-33 is a D06 integration follow-up. Numeric dependencies refer to RB rows. Work from latest HANDOFF on a separate implementation branch after the relevant foundations exist. No change to current MV scope. One writer per branch. Keep original saves and IDs. Record changed files, commit, reproducible command or fixture, result, limitations and next eligible row. No manual PO testing.

External gates: D01 identity/claims at RB-06, D02 module and operation state at RB-11, D03 TE-15 at RB-05, D04 procurement at RB-20 and IPU at RB-25. TE-22 shares RB-11 and RB-14 evidence. Do not depend on TE-23 for initial service. Full construction is gated by D06. Use owner-only test scope while ACL remains unsupported and do not claim multiplayer acceptance from that fixture.

| ID | After | Implementation and acceptance |
|---|---|---|
| RB-01 | - | Audit actual D01–D04 branch interfaces and Forge movement/claim hooks. Record verified pins and unresolved gaps. |
| RB-02 | 01 | Define robot and ticket records, version handling, monotonic lease epoch and one-authority ledger. Reject duplicate identities and malformed data. |
| RB-03 | 02 | Register wheeled IV chassis, CPU, empty battery and RT01. Verify isolated dedicated boot and part identity across removal. |
| RB-04 | 03 | Build one physical charging dock. Test GT input, capacity clamp, occupied berth and zero charge on unload. |
| RB-05 | 02 | Connect one real TH06 service incident to one target generation. Duplicate event produces one ticket. Verify no regressions to local service. |
| RB-06 | 04,05 | Bind owner, district and reachable service port. Reject foreign claims, replaced hosts and lost permissions. |
| RB-07 | 06 | Implement bounded ground route search with support and clearance. Measure visited nodes and no forced loads. |
| RB-08 | 07 | Meter paid movement and reserve. Assert 44,000 pass, 43,999 fail and 32,000 detour abort fixture. |
| RB-09 | 08 | Reserve part, return slot and maintenance lease. Verify atomic pickup, cancelled pickup and split inventory fault. |
| RB-10 | 09 | Drive a physical server actor to target. Block an edge and observe reroute, return and stranded cases with exact cargo. |
| RB-11 | 10 | D03 TE-22 shared command. Isolate and exchange equivalent drive once. Race depot and robot, verify one receipt and unchanged paid progress. |
| RB-12 | 11 | Return worn component and recharge. Test occupied return port, cancellation after exchange and delayed acknowledgement. |
| RB-13 | 12 | Inject unload and restart at pickup, travel, commit and return. Verify one worker, one lot, no replay or ghost drops. |
| RB-14 | 13 | D05-A automated IV round trip. Craft the first kit in a disposable world, service a remote worn drive, inspect console and count items and EU. Attach evidence to TE-22. |
| RB-15 | 14 | Add flight chassis. Compare both chassis on flat and multi-floor routes. Check hover, landing reserve and ground-only rejection. |
| RB-16 | 15 | Add RT02. Verify stack limits and ticket ownership at capacity with both chassis. |
| RB-17 | 16 | Add RT03. Round trip a sealed filled container and compare exact identity, contents and recipient. |
| RB-18 | 14 | Add RT05 read-only machine inspection with permission and visibility tests. |
| RB-19 | 14 | Add RT04 registration and capability gating. Assert no unapproved placement, including forged packets. |
| RB-20 | 14 | Connect D04 procurement. Test one delayed delivery after duplicate requests, budget denial, revoked ME link and cancellation. |
| RB-21 | 15,20 | Reserve urgent capability pools. Exercise 8 robots and 2 reserves, ordinary lending, delayed urgent return and no cargo abandonment. |
| RB-22 | 15 | Add transit contention control. Test repeated opposing traffic with bounded retries, yielding, no phasing and visible bottlenecks. |
| RB-23 | 14 | Compile typed graph templates and enforce step budgets. Reject unsafe cycles, inaccessible actions and malformed payloads. |
| RB-24 | 16,17,18,19,20,23 | Build template editor and dry run. Confirm no resource writes on preview, graph revision pinning and blocked D06 nodes. |
| RB-25 | 21,22,24 | Integrate measured EU and IPU. Test drained planner capacity with existing safety and return work still operational. |
| RB-26 | 25 | Implement player-selected district modes and physical caps. Test denial reasons, one executor and idle-dock migration interrupted by restart. |
| RB-27 | 26 | Batch group scheduling. Compare physical and grouped routes for timing, collisions, energy, cargo and receipts under identical inputs. |
| RB-28 | 25 | Ship six fleet panels with actual data, attribution and localized reasons. Verify missing telemetry does not recommend expansion. |
| RB-29 | 27,28 | Resolve survival recipes, assets, NEI and EN/RU/DE quest events. Verify every delivered tool has an obtainable path and no original recipe edits. |
| RB-30 | 29 | Run two-client claims, ownership changes, orphan recovery and migration tests with duplicate identities and no private cargo leakage. |
| RB-31 | 29 | Profile many districts, blocked crossings and charging queues. Report p95 tick cost, queue ages, packet sizes and capacity tradeoffs. |
| RB-32 | 30,31 | D05 release evidence. Run actual GTNH 2.9.0 and GTNL fixtures, build, domain and quest checks. Publish scope and remaining integration gaps. |
| RB-33 | 18,19,24 | D06 follow-up after blueprint API exists. Compare authorized scan with blueprint. Place one paid approved block and reconcile interrupted placement without duplicate debit. |
