# D12 · Operator scenarios and acceptance fixtures

[Contract](D12-industrial-autonomy.md) · [Tasks](D12-backlog.md) · [D01](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/13) · [D04](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/20) · [D05](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/22) · [D06](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/24) · [D11](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/34)

These examples are synthetic design tests. Thresholds require tuning on the pinned pack. No live throughput or native behavior is claimed.

## Colony rating

Show one integer from 0 to 5 and the unmet transition criteria. Compute the highest contiguous level supported by actual evidence for this colony over an owner-visible evaluation window. Proposed default is 60 loaded game minutes. Include every registered critical service. An empty list, unloaded data or a simulation cannot qualify. Show unknown before initial assessment. When telemetry goes stale retain the last verified level with its timestamp and a stale flag, with no promotion. Downgrade on verified loss of a required condition. A new project cannot erase the evidence of a prior failure.

| Level | Additional evidence required | Example next action |
|---|---|---|
| 0 · Outpost | A verified visited site with a functioning local controller | Wire a local backup supply |
| 1 · Protected | Every critical service has a local buffer, a validated outage profile and a measured load | Demonstrate independent operation through a supply interruption |
| 2 · Locally sustained | Critical services stay above their operating floors for the evaluation window without imports, using actual local power and stock | Demonstrate local replenishment of essential supplies |
| 3 · Self-supplying | Replenish each essential consumable at least as fast as consumption during a qualifying local run, without imports or opening stock depletion | Complete a local repair |
| 4 · Self-maintaining | Complete a paid authorized repair and restore service within the approved limit using locally available resources | Demonstrate bounded expansion |
| 5 · Self-expanding | Complete an authorized local expansion, verify the new output and retain all previous conditions without external resupply during the observation window | Maintain evidence and inspect the next limiting condition |

Use real planned maintenance for qualification. No requirement to break a working machine deliberately. Keep the right to expand separate from demonstrated capability. The level does not grant permissions, activate a wonder or satisfy Industrial Singularity on its own.

## Six acceptance scenarios

1. **Three requested copies.** Approved blueprint v3 permits 2–4 bays per copy, at most three new copies and no demolition. A target of 1000 plates/min starts from 700. Simulated two-bay copies add 100 each. One proposed site needs five bays and another overlaps a protected corridor. Reject both sites and propose alternatives. Only three legal placements with combined utility and recovery coverage can satisfy the target. An edited v4 blueprint invalidates old consent.
2. **Peak versus total.** Project cap 2048 EU/t and 1000000 EU. Existing work draws 1400 EU/t. A parallel 800 EU/t step would draw 2200. Reject concurrent execution even if cumulative energy is affordable. With 600000 EU spent, 200000 held and 100000 protected for recovery, only 100000 EU is free. Two requests of 70000 EU cannot both start. A sequential option still needs a fresh cumulative check.
3. **Scarcity by group.** 1200 plates in storage, 500 protected, 200 already promised to critical services and 100 in other outstanding claims leave 400. Equal division yields 200 each for two eligible shops. A 3:1 policy yields 300 and 100. A second group of circuits can independently favor the earliest deadline. Use disjoint quantities. Existing D11 export holds count exactly once.
4. **Reconstruction.** Minimum 800 plates/min, maximum interruption 1200 ticks. Simulated bypass yields 840. Verify actual delivery before isolating the old line. At 780 abort the next stage and preserve the existing route. A missing robot or reclaimed block prevents unsafe restoration. On restart use the same operation receipts. Never duplicate removed machines or refund spent EU.
5. **Two misses.** Forecast 1000 plates/min. Actual 960 then 940 in two valid windows triggers diagnosis and review. At 960 then 1000 the streak resets. A restart between windows preserves one recorded miss. A repeated packet for the first window never counts twice. A disconnected sensor suspends evaluation. The diagnosis distinguishes missing inputs, power, queues and unknown causes. Require evidence for a claimed cause. Keep existing output running when safe.
6. **Colony isolated.** D11 predicts two hours of supply. Life support needs filters. A permitted local fabrication line can finish its current batch, switch to an already eligible filter recipe and consume unprotected local stock. A finish-only line stays idle after its batch. If no eligible line exists, surface the deficit. No construction, new remote requests or simulated crafting. After reconnect, settle the last local batch before applying a fresh plan.

## Journal, stop and return summary

Use a server-generated monotonically increasing sequence scoped to the owner's permitted projects. Record goal ID and revision, district, actor, reason, rejected alternatives with violated bounds, before/after budget deltas, receipt IDs, predicted versus actual output, checkpoint and recovery status. Filter data by current rights. Archive summaries under bounded retention while preserving unresolved receipts and active checkpoints. Blueprint previews remain available through D06 separately.

On login or opening the journal show one summary since the last acknowledged sequence. Group by project. Count completed changes, consumed resources, remaining limits, missed targets, suspended plans and unresolved recovery. Acknowledge only displayed entries, preserving events that arrived during viewing. Example: “2 sections online. 180 of 300 frames spent. 940 of 1000 plates/min measured. Expansion paused after two misses. Review feeder capacity.” Do not infer filter failure or resource loss without evidence.

Stop requests immediately prevent new admissions across descendants. Resolve in-flight machine work at safe boundaries. Keep stock in verifiable custody. Present recovery steps, cost, current permissions and unavailable items before any manual resume. Crash after a committed step must resume reconciliation, never repeat the original command. Include EN/RU/DE action labels and accessible textual states. Owner-only dedicated server first. Leave multi-user qualification for the public gate.
