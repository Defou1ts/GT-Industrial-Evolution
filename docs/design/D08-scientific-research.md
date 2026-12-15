# D08 · Industrial Science | Detailed design 1.0

Companion to [GDD §8](../GDD-1.0.md). [Programs](D08-programs.md) · [Implementation queue](D08-backlog.md). Future milestone only. Current MV handoff and game code stay unchanged.

## Product decisions

Start at LV with a local instrument on an operating line. Teach a guided comparison of energy and output. Connect D01 telemetry, D07 batches and specimens, D03 heat and power, D06 predictions versus observations and D05 fleet diagnostics as those systems become available. Separate discipline laboratories share compatible measurements. Every conclusion needs its own real confirmation. Validated simulations may cover part of the repeats. Failed experiments retain evidence and improve precision after a verified correction. After manual mastery the player can delegate selection within a goal, bounds and budget.

Unlock optional GTIE routes, improved usable yield, forecasting, dispatch, instruments, automated experiments and joint magic/genetics projects. [D07](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/26) baseline series stays available after the appropriate tier and first successful batch. Preserve original research, machines, recipes and costs. Program names, numbers, machine mappings and thresholds below are tuning proposals. Verify adapters against the pinned pack before enabling a program.

## First playable slice · LV

1. Attach a local meter to one supported machine with permission. No district controller, AE2, server rack or IPU required. Show measurement boundary and unsupported signals. The first adapter must prove exact consumed EU and completed output on a real host. Input power alone is insufficient.
2. Pick a repeatable recipe and one target output. Keep machine, recipe, voltage, initial idle state and output type fixed. The guide prompts the player to change only feed cadence. A uses spaced batches, B continuous supply. Observe actual starts and completions. Never silently change GT settings.
3. In each mode start at an idle boundary, run for at least 1200 loaded ticks and 3 complete cycles, stop feeding and drain the final cycle. Count all elapsed ticks including gaps. No machine sharing during the window. Record idle ticks, delivered target units and EU consumed inside the boundary. Exclude unrelated imports, meter power and byproducts. Pause on unload and invalidate the window if continuity cannot be proven.
4. Compare EU per unit = consumed EU / completed target units and units per game minute = 1200 × completed units / elapsed ticks. Use exact totals before rounding. Zero units means insufficient evidence. Never infer a saving from throughput alone.
5. Choose a mode to confirm, collect a fresh independent window and submit. Require both rates within 10% of that mode's baseline (absolute tolerance 0 for an exact zero). Show what drifted if validation fails. A tie is a valid discovery. The introductory method has no random failure.
6. Unlock a comparison overlay and the next protocol. Show the evidence, the limiting condition and the next action. Emit an idempotent completion event for BetterQuesting.

Fixture with 1200 ticks per window and one unit per cycle. A = 4800 EU / 6 units, B = 9600 EU / 12 units. Both cost 800 EU per unit. B doubles throughput. B confirmation with 12 units and 9600 EU passes. A blocked output or changed recipe marks a confounded window with a guided retry.

## Evidence and laboratories

Server records immutable observation ID, team and ACL, source identity and incarnation, dimension, tick interval, protocol/version, measurement boundary, recipe fingerprint, tier, configuration, units, raw totals, calibration, uncertainty, specimen receipt, real/simulated origin and parents. Preserve summaries used by conclusions. Compact unreferenced raw windows under bounded retention. Exported blueprints never confer discoveries.

A local notebook syncs to a team archive after connection. Material, thermal, computing and robotics labs run separate paid jobs. The archive indexes evidence by topic and signature. Require compatible scope, permissions, version, calibration, units and controlled variables. Only declared unit conversions are legal. Reject overlapping runs as independent repeats, including derived copies. A supporting observation can serve multiple studies. A confirmation is freshly measured after the hypothesis is locked, bound to one program revision and consumed once. Access revocation stops new reads and dispatch. Archive outages queue sync by immutable ID.

D01 supplies completion counters, D03 metered heat and energy, D07 a journal reference plus physically debited specimen when destructive, D05 battery delta with load and route, D06 a prediction frozen before observation. Missing data is unknown. Do not infer material quality from a merged stack beyond its guaranteed grade. Native GT research adapters check actual grants and pay native costs.

## Method, model and failure

States are locked → ready → guided → collecting → analysing → confirmation → published. A failed run branches to diagnosis and returns to collecting after correction. Blocked jobs display the missing input, permission, power or compute, preserving paid progress. Mastery is the first manually approved successful protocol revision per team. A new method always starts guided.

For programs marked model eligible, validate a frozen D06 model against two independent real holdouts outside training and confirmation. Require every predicted metric within 5% on each, with explicit absolute tolerance for zero. Bind validity to equipment, protocol, recipe, calibration and sampled parameter range. Invalidate on drift or changed signature. Replace at most floor(N/2) of N supporting repeats. Simulation costs compute, produces no items, mastery, validations or confirmations and cannot train itself recursively.

Only programs marked probabilistic roll. For valid runs start at 70%, add 5 percentage points per qualified instrument upgrade (max 10), 5 for an extra paid reference and 10 per distinct verified correction (max 20), cap 95%. After three valid misses the next valid corrected run succeeds. An in-tolerance repeat with a fresh reference can resolve residual noise. Invalid setups never roll. Store run ID, inputs, RNG state and result atomically before revealing it. Retries of that ID return the same receipt. Preserve raw readings and show the dominant uncertainty, e.g. sensor drift → recalibrate → verify against a reference. Repeating a known fault gives no precision bonus. Random outcomes never waive confirmation.

## Automation contract

After mastery allow replay, then bounded next-experiment selection via [D04](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/20). Require explicit goal, allowed recipes, parameter intervals, trial limit, time limit, EU, IPU, material caps and protected stocks. Rank feasible trials by expected reduction of the largest uncertainty per paid cost, tie by stable ID. Preview why, reserve once and recheck before dispatch. Stop at goal, cap, revoked permission, missing inputs or no informative candidate. Never issue an uncapped AE2 order. Physical trials always pay inputs and power. Only eligible GTIE adjustments can change yield. Reconcile existing receipts before restart, never double-charge or duplicate rewards.

Research screen tabs show method steps, live A/B comparison, archive provenance, error diagnosis, queue, remaining budgets and unlock preview. Provide EN/RU/DE labels, units and actionable failures. Use bounded server sampling with no forced chunks. No release claim until client and dedicated Survival checks pass.
