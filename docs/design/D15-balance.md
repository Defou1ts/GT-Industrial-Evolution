# D15 · Candidate balance tables and acceptance fixtures

[Progression](D15-global-progression.md) · [Tasks](D15-backlog.md). All numbers are test inputs for balancing. Product decisions concern the rules. Use the three GDD candidate presets initially. Profile tuning applies exclusively to qualified GTIE content. No change to native recipes, mutations, research, power packets, world access, safety checks or eligibility.

## Per-lane parity and specializations

Compare an original host and a qualified GTIE module on the same recipe, tier, overclock rules, input quality and supplied conditions. With no specialization, one lane has the same time, EU per operation, ingredient amounts and native outputs. Show GTIE facility overhead separately. One physical module authorizes at most its actual lanes. Never count throughput from an empty socket. Physical parallelism consumes proportional supplies and available power.

Proposed alternatives after physical investment: compact routing reduces space at higher cooling demand, efficient drive lowers GTIE overhead at a larger footprint, reliability assembly reduces GTIE wear at a higher component cost. A D08 discovery may open a more efficient GTIE finishing route requiring equipment and a verified sample. D07 baseline production stays available after the tier and first paid batch. A native map cannot be rewritten or run below its host requirements.

## Diminishing returns

For one eligible metric sum nonnegative fractional contributions x across D08, equipment, magic and D13 once per unique effect source. Let C = min(tier ceiling, process ceiling). For C > 0 use gain = C × x / (C + x), otherwise zero. Clamp final gain to C and separately account for penalties. Apply once after host eligibility. No recursive bonus to generated bonuses. Use fixed-point or exact ratios and overflow-checked arithmetic. Keep a breakdown of raw, effective and limiting factors in the UI.

| Effective operation tier | Speed gain cap | GTIE EU per completed operation savings cap | GTIE wear reduction cap |
|---|---:|---:|---:|
| Steam–LV | 0% | 0% | 0% |
| MV–HV | 10% | 5% | 10% |
| EV–IV | 20% | 12% | 20% |
| LuV–ZPM | 30% | 18% | 30% |
| UV–UHV | 40% | 22% | 35% |
| UEV–UIV | 50% | 25% | 40% |
| UMV–UXV+ | 60% | 30% | 45% |

| Process | Speed cap | EU savings cap | Wear reduction cap |
|---|---:|---:|---:|
| Native recipe or external host operation | 0% | 0% | 0% |
| GTIE mechanical finishing | 50% | 25% | 40% |
| GTIE thermal treatment | 30% | 15% | 30% |
| GTIE hybrid finishing | 25% | 12% | 25% |
| GTIE analysis work | 40% | 20% | 0% |
| Confirmation intervals, commissioning and D14 clocks | 0% | 0% | 0% |

Use the qualified recipe and host tier, capped by the lower applicable tier. A later controller alone never upgrades an early recipe. Duration = ceil(base ticks / (1 + speed gain)), at least one tick. Total EU = ceil(base EU × (1 − savings)), at least the process minimum. Enforce actual EU/t, heat, cooling and tier limits after rounding. If faster operation would overload a circuit, select a legal slower setting or do not admit. No output duplication, free materials, accelerated server ticks or bypassed native costs. D08 quality changes reduce documented GTIE penalties only.

Fixture: a LuV mechanical operation with speed contributions 10%, 20% and 30% has x = 0.60 and C = 0.30. Effective gain is 20%. A 120-tick process takes 100 ticks. The same x on a native recipe gives zero. For a 12000 EU operation at 100 ticks without savings, demand is 120 EU/t, up from 100 EU/t. A 110 EU/t service limit prevents the requested speed.

## Profile inputs

| Parameter | Standard | Engineering | Expert |
|---|---:|---:|---:|
| GTIE batch target / scalable consumable cost per output | 1.00 / 1.00 | 1.10 / 1.05 | 1.20 / 1.10 |
| Auxiliary EU / added heat / operating reserve | 1.00 / 1.00 / 10% | 1.05 / 1.10 / 15% | 1.10 / 1.20 / 20% |
| Wear / safe stop consequence | 1.00 / inspect | 1.15 / service | 1.30 / replace affected GTIE insert |
| Extra supporting D08 repeats / instrument uncertainty | 0 / 1.00 | 1 / 1.05 | 2 / 1.10 |
| D14 cumulative recovery allowance per phase attempt | 1200 ticks | 900 ticks | 600 ticks |
| Robot service / autonomous infrastructure upkeep | 1.00 / 1.00 | 1.10 / 1.05 | 1.20 / 1.10 |

Standard uses safe stop by default. All profiles keep safe custody. Never damage the world or delete inventories. Apply extra repeats to eligible experimental programs only. Keep guided LV and mandatory real confirmations intact. Keep D08 failure protection. Reserve percentages apply to operating power headroom, never overwrite player stock floors. Scale eligible GTIE consumables per output once, represent exact integer batches, preserve fixed catalysts and never scale a unique wonder component. A batch target is a preferred scheduling amount, never an additional cost multiplier. Round up at a declared batch boundary. Reject positive recycling loops.

Profile changes require preview. Bind each active batch, experiment, work order and reward to its original version. Finish or settle those jobs before applying a new profile. Keep unique event IDs and claims, no duplicate unlocks. Never reduce a running challenge by switching difficulty. Preserve old saves with a documented Standard fallback for new settings.

## D14 sector coefficients

| Peak stream | Standard | Engineering | Expert |
|---|---:|---:|---:|
| Mechanical production and material delivery | 80% | 85% | 90% |
| Available useful energy after losses and protected reserve | 75% | 80% | 85% |
| Scientific analysis and compute | 70% | 80% | 85% |
| GTIE arcane and living intermediates | 65% | 75% | 80% |
| Robot and orbital assembly work | 70% | 75% | 85% |

Apply one coefficient to each separately measured stream. Do not aggregate incomparable units. Preserve all seven live role proofs, minimum quantities, native gates and common stability intervals. Each eligible stream declares its independent minimum F, metric, representative workload and valid window length. No default zero when data is missing. Floors require measured pack tuning.

Proposed sustained sample: three consecutive complete non-overlapping windows for one workload and configuration. For variable cycle lengths require at least one full representative cycle per window. Include idle time under valid demand. Take the lowest useful rate of the three as one certified result. B is the maximum of all such verified results for the current configuration. Keep this result through restart and raw history compaction. Exclude transferred inventory, unverified simulation, duplicate events and disconnected samples. A single burst cannot set B.

Server signature includes scope, eligible production topology, recipe family, actual lanes, upgrades, material route, supply and cooling limits, profile and rule version. Cosmetic block changes, switching a machine off, pausing orders, rename or reconnect cannot reset the record. A verified rebuild triggers new calibration for affected streams only. Returning to a known signature restores its record. Keep old records for audit. Freeze the signature and target before starting. A material change during execution pauses affected scoring for requalification. No silent lowering or automatic victory.

Preview P = max(F, ceil(k × B)) before launch. Show contributing windows, active signature, B, F, k, computed peak, phase quotas, recovery allowance and constraint failures. D14 quantities still use the larger of the minimum volume and the rate-derived volume. Reject an infeasible target visibly.

Fixture: at Standard mechanical F = 600, certified runs [990, 5000, 1000] and [1100, 1090, 1110] give B = 1090 and P = 872 per minute. A verified rebuild with only [900, 930, 910] gives B = 900 and P = 720. Reverting restores 872. A site with B = 300 still needs 600. A run lacking three verified windows remains unqualified.
