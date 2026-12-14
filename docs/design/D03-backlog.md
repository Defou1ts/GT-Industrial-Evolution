# D03 — Codex backlog

[Specification](D03-thermal-engineering.md) · D02 tracker #15 · All work planned. Preserve current MV queue. Implement by dependency after corresponding infrastructure exists. Each row requires a committed change and reproducible automated evidence. Split content rows by device where required. No PO manual QA.

| ID | Depends on | Work and acceptance evidence |
|---|---|---|
| TE-01 | MM-056 | Define fixed-point heat and wear ledger. Test overflow, fractional carry and conservation after repeated transfer. |
| TE-02 | 01, MM-011 | Couple heat to paid recipe steps. No generation from overhead, failed payment or duplicate callbacks. |
| TE-03 | 02, MM-005 | Implement TH01 casing and fair passive cooling. Reproduce two/four-lane traces and 5,500/7,000 tick thresholds. |
| TE-04 | 03, MM-013 | Latch local trips, maintain passive cooling, reset only with acknowledgement. Test 600 tick recovery and simultaneous interlocks. |
| TE-05 | 01, MM-007 | Bind real filled loops to typed ports. Verify closed topology, invalidation, length limits and unloaded edges. |
| TE-06 | 05 | Implement TH02 and pressure budget. Compare short/long paths, zero flow on insufficient EU, no fluid consumption by circulation. |
| TE-07 | 06 | Implement TH03. Verify two secondaries on one primary with no fluid mixing, equilibrium overshoot or energy gain. |
| TE-08 | 07 | Implement TH04, water protection and fault propagation. Remove one pump then primary supply, compare affected sets and independent air operation. |
| TE-09 | 02, MM-029 | Persist three wear counters. Accelerated tick test reaches first service at 1,800,000 nominal paid ticks, never while idle. |
| TE-10 | 04, 09, MM-030 | Manual isolation and equivalent replacement. Test mid-operation trip, retained progress, worn part return and rejected downgrade. |
| TE-11 | 08, 10, MM-012 | Persist coupled snapshots. Inject interrupted saves, unload/rejoin and hot dismantling. Verify exact ledger or documented quarantine. |
| TE-12 | 08, 10, MM-032 | SCADA thermal view and alarms. Client checks for fault scope, reset reason, stale state, permissions and three languages. |
| TE-13 | 08, MM-008 | Resolve real HV TH01–04 BOMs, casing/ports and water identity. Verify bootstrap in original equipment, NEI and no recipe changes. |
| TE-14 | 11, 12, 13, MM-011, MM-013, MM-030 | MM-057 acceptance. Run actual HV plant on air then liquid with two independent branches, power loss, wear service and restart. Record EU, HU, throughput, client and dedicated traces. |
| TE-15 | 14 | EV TH06 depot. Verify parts inventory, full returns, reservations, owner checks and retry. |
| TE-16 | 14 | TH05 preheater with first reachable GTIE reagent. Demonstrate paid heat transfer and no original recipe discount. |
| TE-17 | 14 | Implement TH09 district rejection and shared quotas. Profile graph updates, fairness and unloaded branch handling. |
| TE-18 | 14 | Versioned enthalpy and phase model. Verify boiling, freezing, condensation, signed energy migration and mass closure. |
| TE-19 | 16, 18 | TH07 steam export and TH08 condenser. Test water, output blockage, minimum source temperature and worst-case net EU loss before enabling. |
| TE-20 | 18 | Qualify eight coolant profiles with actual registry references, production gates and distinct operating ranges. Test incompatible fluids. |
| TE-21 | 20 | TH10 refrigeration. Verify a paid cold-side transfer and full hot-side rejection including work. |
| TE-22 | 15, robotics | IV robot service adapter. Race depot against robot on same module and verify one real replacement. |
| TE-23 | 15–22 | Full branch QA. Automated full-pack and GTNL compatibility, survival sourcing, multiplayer, performance, migrations, quests and localization. Report any unverified gate. |

Bare numbers refer to TE rows. MM references are [D02 tasks](https://github.com/Defou1ts/GT-Industrial-Evolution/blob/0b1c163b187e1e7ee42c6af219d277f70ff50679/docs/design/D02-backlog.md). TE-14 supplies the evidence for MM-057. Later rows are separate from that early release gate. Report task, commit, commands, measured versus expected values, limitations and next eligible work.
