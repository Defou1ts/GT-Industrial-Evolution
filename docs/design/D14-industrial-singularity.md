# D14 · Industrial Singularity | Design 1.0

[Evidence and history](D14-evidence.md) · [Delivery queue](D14-backlog.md) · [GDD](../GDD-1.0.md) · [D12](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/36) · [D13](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/38)

Future 1.0 milestone. Keep MV work and original GTNH progression intact. Industrial Singularity is a civilization achievement. D13 retains exactly seven wonders. The choices below are fixed. Names, numeric examples, recovery accounting and precise phase boundaries are proposed defaults for D15.

## Ten decisions

| # | Player decision | Observable outcome |
|---|---|---|
| 1 | Complete one autonomous end-to-end project across multiple districts and colonies | Verify a connected chain of actual work under one goal without manual commands |
| 2 | Combine minimum requirements with measured capacity | Freeze a separate target per required output before entry |
| 3 | Raise load across all seven, peak together, verify recovery | Require overlapping live evidence, including after peak |
| 4 | Service one chosen line, raise EU draw within consent, spend and replenish local reserves, compare with D06 | Four traceable events with preconditions and outcomes |
| 5 | Useful volumes and short stable windows | No fixed marathon or credit for waiting offline |
| 6 | Observation and emergency stop only during autonomous execution | Block manual intervention and expose one always-available stop |
| 7 | Limited automatic recovery, then repeat affected phase | Retain prior passed phases when their evidence is still valid |
| 8 | Synchronization → base tour → interactive history | Skipping visuals never changes victory or hides history |
| 9 | OS proposals and player-authored projects | Optional projects with adjustable difficulty after victory |
| 10 | Six personal history views | Use real records, mark gaps and omit global rankings |

## Entry and qualification

Require authoritative original endgame evidence including the approved Stargate milestone, plus seven distinct D13 identities in the same civilization with successful first activation and fresh operational status. Verify the pinned GTNH milestone adapter before enabling. An item in inventory, seven screenshots or seven old flags are insufficient. Show missing proof and the next action per condition.

The owner selects one connected project, authorized areas, resource ceilings, service line, safe alternate route, load ceiling and permitted recovery actions. D06 models the run. D12 evaluates permissions and locks its revision. Owner approval precedes the measured run. Example qualification project: colony A supplies a qualified local concentrate through AE2, district A finishes a D07 part, district B assembles a module and D05 installs it in colony B. Confirm that the module performs one paid useful operation there. Require at least two distinct districts and two distinct colonies with causally linked work receipts. Verify actual contribution rather than controller count. Preserve D11 world gates. Ownership, material identity and receipt lineage must agree across every handoff.

Use a scoped, server-enforced observation mode during qualification and each scored phase. Permit read-only navigation and emergency stop. Prevent direct commands, recipe edits, manual deliveries, automation-rule changes and remote agent overrides affecting the trial. If an external write cannot be blocked, invalidate the affected attempt. Unrelated play outside the dependency scope remains available. Preapproved D12 actions may run within existing grants. If D12 requires a new approval, leave scored mode before accepting it. No authority escalation.

## Load contract and proof

For each mandatory stream i, define the unit, recipe family, disjoint completion boundary, eligible hosts, minimum peak rate Fᵢ, representative measured rate Bᵢ, workload factor kᵢ, minimum quantity Vᵢ and phase fractions. Proposed peak rate Pᵢ = max(Fᵢ, ceil(kᵢ × Bᵢ)). Proposed phase quota Qᵢ = max(Vᵢ, ceil(Pᵢ × phase fraction × reference minutes)). Reference minutes convert rates to quantities only. Require the rate threshold over a short complete window as well as the delivered quota. One abundant stream cannot replace another. Use native units for EU, work and completed products. Measure service uptime and AE2 confirmed deliveries separately.

Use D01 server counters and real qualified output across the relevant network, including idle time. Proposed B is the median of five recent complete representative windows, cross-checked against a fresh loaded calibration and a retained comparable sustained baseline. Use the higher verified sustained result for an unchanged installation. Exclude transient bursts, storage transfers, recycled imports, simulated production and replayed events. Missing or changed topology requires fresh calibration. Do not silently lower a target on failure. Freeze scope, baseline, D06 prediction, floors, deadlines, phase definitions and configuration version before start. Explain every target in the UI. If a floor or approved EU limit is infeasible, show the deficit before committing.

## The Great Experiment

| Step | Work | Exit evidence |
|---|---|---|
| Q · Qualification | Complete the connected autonomous project | Proven installed output, locked targets and no manual commands |
| A · Ramp | All seven take real scheduled work at increasing setpoints, for example 50% then 75% | Each step meets per-stream quotas and a common stable interval |
| B · Peak | All seven run at their declared peak targets while the selected line enters safe maintenance. Apply the approved incremental EU workload and draw the designated local service stock | Concurrent live proof, actual debit and measured demand within the authorized ceiling. Active bypass preserves minimum output |
| C · Recovery | Return the serviced line, remove additional load, replenish local stock and compare actual output with the frozen D06 forecast | Verify all seven at normal operating bands, restored inventory, no unresolved claim and recorded prediction errors |
| D · Completion | Revalidate qualification, seven identities, original endgame and every required phase receipt | Commit the unique completion event before any presentation |

Agree the maintenance target and alternate capacity before starting. Never dismantle a wonder or sacrifice essential service. Maintain a dedicated test allocation above the D11 protected floor. Draw it once for a real local purpose and refill with new qualified supply. Include concurrent ordinary loads in the EU/t cap. Use useful paid work, never fictitious drain. Reject over-cap commands before dispatch. Record D06 error by stream as absolute difference divided by nonzero forecast. For zero forecasts show absolute difference. Proposed rule: a forecast discrepancy requires diagnosis and comparison, with success governed by actual contracted thresholds. Preserve D12's two-miss expansion review. No forced ME blackout or emergency fleet test.

## Recovery and repeat semantics

An operational loss such as one wonder losing power stops scoring immediately. Record the first fault tick, freeze quota credit and clear the interrupted stability window. Allow only preauthorized autonomous recovery within one cumulative grace allowance per phase attempt. Example: 1200 running server ticks total. A second fault cannot reset the allowance. Safe operation resumes only after all seven are freshly verified. Preserve verified output from the same attempt, require a new full common stable window and record the outage.

If recovery exceeds the allowance, enter repair mode. The owner may intervene outside scoring. Recheck prerequisites and repeat the entire affected phase with a fresh attempt ID, fresh quotas, fresh fault allowance and zero prior window credit. Do not refund spent resources or count old goods again. Restore the phase entry conditions explicitly. For a recovery-phase retry, re-establish the authorized draw and load state through measured preparatory work. Invalidate earlier phases only if their recorded dependencies changed. D13 full commissioning retries remain separate.

Emergency stop always works. It bypasses grace, halts new dispatch and drains paid work at safe boundaries. Preserve receipts and require an explicit phase restart. Permission loss, unsafe states and ambiguous custody go directly to a safe hold. No wall-clock or server-offline credit. Persist phase, attempt, consumed grace, receipts and evidence revisions. On resume revalidate them and start a fresh uninterrupted stability window. An observer disconnect alone grants no credit and does not cancel verified server work. No forced chunk loading.
