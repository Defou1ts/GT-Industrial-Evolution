# D04 · Codex backlog

[Design](D04-digital-industry.md) · [Hardware](D04-hardware.md)

35 planned tasks. IDs are DI numbers. All listed predecessors are required, hyphen means entry point. D01 authorization and telemetry, D02 owned lots and D03 heat viability must be real for their respective integration tests. Preserve active MV HANDOFF. Start with the first eligible task after prerequisites, one writer per implementation branch. Do not claim actual AE2 support from mocks. Each row needs a commit, automated test or reproducible probe, evidence and explicit unavailable cases. No user testing required.

| ID | After | Deliverable and acceptance |
|---|---|---|
| DI-01 | - | Resolve pack manifest and pin AE2, NEI and optional fluid APIs. Publish a capability matrix with source references and actual test results. |
| DI-02 | 01 | Isolate adapters. Boot dedicated server with optional extensions absent and present. |
| DI-03 | 02 | Register DH01 and bind real powered ME grid. Reject foreign player and invalidated grid. |
| DI-04 | 03 | Read scoped stock snapshots. Demonstrate stale, split and revoked states without exposing contents. |
| DI-05 | 04 | Register DH02 and DH03. Open one authenticated console with measured server EU and IPU. |
| DI-06 | 05 | Quote one deterministic item. Show missing inputs, CPU unavailable and quote expiry. |
| DI-07 | 06 | Persist request identity, budget holds and receipt ledger. Inject interrupted writes before external submission. |
| DI-08 | 07 | Submit a confirmed request exactly once in the normal path. Double click and replay must reuse identity. |
| DI-09 | 08 | Correlate real ME delivery and partial receipts. Unrelated stock insertion never completes a job. |
| DI-10 | 09 | Reconcile timeouts, cancellation and two-JVM restart. Unknown submission stays frozen. |
| DI-11 | 10 | First slice demo with physical ME CPU and client, real delivery and no repeat after restart. |
| DI-12 | 11 | Implement policy consent and budget windows. Race two requests against 15 remaining units. |
| DI-13 | 12 | Implement minimum and target replenishment. Verify 804 demand, 512 cap and duplicate suppression. |
| DI-14 | 13 | Add forecast with confidence fallback. Verify 272 reorder point and missing-history behavior. |
| DI-15 | 12 | Implement district advisory quotas. Show external consumption can exceed a soft share. |
| DI-16 | 15 | Register DH05 and reserve D02 lots. Foreign export and double assignment fail. |
| DI-17 | 16 | Support local fluid lots. Verify 1500 mB fixture in partial and atomic modes. |
| DI-18 | 17 | Certify processing provider handshake. Reject missing fluid before taking ME work. Prove no duplicate local and ME debit. |
| DI-19 | 04 | Import NEI choice on client and re-resolve server recipe. Reject stale and forged references. |
| DI-20 | 19 | Validate tools, selectors, fluids, machine profile, NBT and chance semantics against actual fixtures. |
| DI-21 | 20 | Implement material rule index and eligibility diff. New plate prompts once and consumes no blank on discovery. |
| DI-22 | 21 | Deduplicate signatures and preserve alternative recipes. Show incompatible and ambiguous candidates. |
| DI-23 | 22 | Preview slot placement with authorization and blank counts. A changed interface invalidates the affected row. |
| DI-24 | 23 | Register DH04 and write real patterns. Verify successful, partial and uncertain writes across restart. |
| DI-25 | 24 | Drain and migrate a set. Interrupt after removing one entry and prove only one active copy. |
| DI-26 | 18 | Register DH07 and connect verified D02 processing sublots. Ordinary AE2 jobs remain advisory for routing. |
| DI-27 | 26 | Schedule by ETA and shared resource constraints. Hot idle line loses to eligible queued line. |
| DI-28 | 27 | Reserve urgent capacity with idle lending. Reclaim after one committed operation without cancellation. |
| DI-29 | 05 | Register DH06. Meter paid compute windows, partial power and server loss. |
| DI-30 | 29 | Implement app budgets and priority queues. Demonstrate four-window forecast and starvation handling. |
| DI-31 | 14,28,30 | Build five dashboard panels. Verify receipt totals, ETA uncertainty and actionable diagnostics. |
| DI-32 | 25,31 | Verify equipment survival recipes, NEI visibility, original assets, localized UX and stable quest events in EN/RU/DE. |
| DI-33 | 32 | Run dedicated multi-user tests for races, claims, disconnect, network merge and replacement. |
| DI-34 | 32 | Profile queue caps, packet sizes and dirty-index work under load. Stress interrupted saves and migration. |
| DI-35 | 33,34 | Run full GTNH 2.9.0 and GTNL acceptance. Publish supported capabilities, evidence and unrun cases. |
