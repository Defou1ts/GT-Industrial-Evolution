# D04 · Digital Industry & AE2 · Design 1.0

14 December 2026 · Planned 0.4 workstream · [Hardware](D04-hardware.md) · [Backlog](D04-backlog.md)

Use [GDD](../GDD-1.0.md), [districts #13](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/13), [manufacturing #16](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/16) and [thermal engineering #18](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/18). These designs may still live on separate branches. Preserve current MV work and original GTNH progression. All algorithms, unlock tiers, capacities, fixtures and costs below are proposed implementation defaults. The ten choices are the product decisions.

## Decisions and gameplay

| PO | Decision | Demonstration |
|---|---|---|
| 1 | Gradual budgeted AE2 auto-start | Observe → approve one quote → authorize a bounded recurring policy |
| 2 | Thresholds then forecast | Show why replenishment will start before the floor is reached |
| 3 | Persistent rule for all suitable plates | New material produces a reviewable proposal without consuming a blank |
| 4 | NEI import, validation, duplicates, placement preview and migration | Move an active workshop's pattern set without duplicate jobs |
| 5 | Physical GTIE fluid reservation before ME fluid capability | Hold actual local fluid only for the intended batch |
| 6 | Schedule using queue, power, heat and supply | Skip a hot line even if its queue is shorter |
| 7 | Soft district quotas plus hard reserves | Other districts see shared stock, protected physical lots remain inaccessible |
| 8 | Lend idle urgent lanes | Return at a safe boundary without losing paid progress |
| 9 | Player budgets IPU per app and prioritizes queues | Slow forecasting first if the operator favors dispatch |
| 10 | Five dashboard views | District flows, orders and ETA, shortages, energy/heat/service, bottlenecks and recommendations |

The first use case is one authorized player inspecting one ME network, quoting a deterministic item, confirming one order and observing one attributable delivery. Extend to an HV Bender supplied by an EV Gateway, then batches, fluids and multi-plant optimization. Existing early ME installations stay usable. No unlocking unavailable GTNH technology, editing GT recipes or requiring a new terminal for ordinary AE2 use.

## 1. Authority and integration boundary

AE2 owns storage, patterns, crafting CPUs and external crafting. The OS owns requests, budgets and policy. D02 owns actual module operations and finite buffers. D01 grants remote access and records observations. D03 supplies thermal viability. IPU never supplies ME crafting capacity or original research compute.

[Baseline dependencies](https://github.com/Defou1ts/GT-Industrial-Evolution/blob/e65885c458c2e0c00545354dc6c95113f7548e36/dependencies.gradle) do not declare a direct AE2 dependency. Resolve the installed pack, exact AE2 fork, NEI and fluid extensions before binding. Do not assume any method, durable job handle, cancellation guarantee or selectable provider. Gate each capability separately. A missing integration disables its feature and leaves ordinary GTIE operational. Client NEI chooses a candidate only. The server resolves and validates all recipe and pattern data independently.

Choose exactly one execution owner per requested quantity. For ordinary ME crafting submit once through AE2. OS cannot promise a particular machine for arbitrary ME jobs. For targeted scheduling use a verified processing provider accepting an actual ME work request and delegating bounded sublots to D02. Never submit a second ME craft for those sublots. Until supported, show routing suggestions only. Local D02 orders remain possible without ME.

## 2. Permissions and staged automation

Proposed EV read-only → EV confirmed batches after successful link → IV recurring policy after a verified delivery → LuV forecast and cross-plant dispatch. Higher tier never implies consent. Owner or delegated engineer grants a named policy for one district, ME network, allowlisted outputs and destinations. Operator may run approved quantities. Viewer cannot spend. Enforce intersection of GTIE role, claims, ME rights, active terminal session and network identity at preview, submission and mutation. Owner-only until roles work. No cross-district control without the formed D01 Center. No access through a disconnected link.

Policy fields include owner, revision, item key including supported NBT, batch ceiling, outstanding job limit, per-material spend caps, EU limit for controlled loads, time window in loaded server ticks, expiry and stop switch. Missing required limit disables automatic execution. Default automation off. Explicit approval shows quantities, remaining budget, provider, uncertainty and destination. Distinguish limits on submitted output quantity from actual ingredient or energy caps. If AE2 cannot expose or enforce a required bound, block automatic submission with BUDGET_UNVERIFIABLE. Never represent a forecast as a hard limit.

Reserve worst-case bounded spend atomically before submission against remaining = cap − committed spend − outstanding holds. Revalidate quote, stock, access, revision and request key. Settle measured costs and release confirmed unused amounts only. Holds survive window rollover, gateway restart and edits. No double reset via reconnect. Example cap 100, spent 55, held 30 leaves 15. A 16-unit request is rejected. Two concurrent 10-unit requests cannot both pass.

## 3. Job state and recovery

Persist request UUID, parent and child lot IDs, actor, policy/window/revision, ME binding, recipe fingerprint, demand, holds, delivery totals, external evidence, state and monotonic revision. Keep a single authority per request across gateways. States follow:

Draft → Quoted → Held → SubmitPending → Accepted → Running → Delivered → Settled.

Rejection before acceptance releases confirmed untouched holds. A timeout after submission becomes Reconciling. Query the original external operation where possible. Without trustworthy identity or evidence freeze that demand and its reservations for operator reconciliation. No blind retry. A second click returns the existing request. Stock increase alone cannot establish delivery. Completion requires an attributable receipt at the defined destination. Unsupported attribution must be displayed as unverified.

Cancel stops new assignments, requests external cancellation if available and drains committed D02 work. Partial delivery credits each receipt once. On loss of power, permissions, network split, merge or controller replacement freeze new writes and revalidate bindings. Already submitted AE2 work can continue independently. Show that distinction. Never auto-refund uncertain transfers. Journal before and after external calls, test crashes on both sides and document limits of independently saved stores.

## 4. Stock and forecasts

Use one canonical accounting scope per item and district. Free = accessible on-hand − unavailable lots still included in that observation. Never subtract physically removed lots twice. Projected = free + confirmed undelivered inbound assigned here − uncovered demand. Count each reservation, inbound and obligation once. A pending unknown external submission inhibits replacement demand. Shared quotas guide dispatch but cannot isolate resources from independent ME consumers. A hard lot is real material moved to protected GTIE storage and excluded from generic extraction.

Start replenishment when projected < low, target high. Require 0 ≤ low < high. Size = min(high − projected, batch cap, verified budget allowance). Round only to supported recipe batches without exceeding any limit. Explain residual shortfalls. Maintain one pending replenishment intent per policy and key. Fixture low 256, high 1024, free 180, inbound 40 yields demand 804. A cap of 512 launches at most 512. Repeated refresh cannot submit another copy.

Forecast uses observed consumption excluding transfers, and actual lead time from submission to receipt. Proposed reorder point = max(low, ceil(rate × p90 lead time) + safety stock), capped at high. Use consistent loaded-time units. Require ten completed batches and 80% coverage across six observation windows. Otherwise show threshold fallback. Never assume missing observations are zero. Example 12/min × 20 min + 32 = 272. At projected 260 forecast starts earlier than the fixed 256 floor. Show the inputs, confidence and reason. Forecast never overrides budget.

## 5. Pattern Studio

Save a Bender rule with output form plate, material filter, eligible machine group, approved variants and target interfaces. Detect newly eligible materials from verified progression/recipe changes. Emit a diff of proposed, existing, conflicting, blocked and obsolete entries. Newly visible NEI entries alone do not prove unlock. Each concrete supported recipe uses its own real blank. The rule is a reusable generator, never a wildcard pattern accepted by every machine.

Inspect selected NEI recipe on the server using D02 profile and actual inputs, outputs, NBT, tool locks, selectors, voltage, environment, fluid access and deterministic provider contract. Never turn chance output into a guaranteed ME promise. Canonical execution signature includes map, concrete counts, fluid identity, tools, output and host constraints. Equivalent signatures are duplicates. Same output with different inputs is a choice, not a duplicate. Group compatible interfaces by authorization, free slots and machine capability. Show exact existing and proposed slots, blank cost, missing tools and rejected rows.

Apply explicit selection against expected revisions. Recheck actual blank and destination for each entry. Preflight layout then commit per entry with a durable result. Stop on unexpected drift, expose partial progress and retry only unresolved, proven-unwritten rows. Never overwrite an occupied slot. A failed write returns the original blank only if non-use is proven. Disable unsupported write paths and keep preview available.

For relocation pause new requests for affected providers, drain jobs, snapshot source fingerprints, validate target, move each original encoded item through a recoverable holding slot, verify destination then resume. No new blank charge for a move. Never expose two active copies. Preserve reservations and pending work on interruption. If a third-party interface lacks safe write semantics, offer a placement plan and identify the missing capability.

## 6. Local fluids and critical stock

Before ME fluid capability, use an authorized physical local GTIE tank. Identify actual fluid and metadata, compatible port, amount per operation, output space and available returns. Hold a specific lot in owned storage before accepting work. Simulation of a third-party tank is never a reservation. The processing provider checks local requirements without advertising fictitious ME fluid inventory. Consume once at D02 commit. Release only unused holds. Missing, empty, unloaded or untrusted tanks block admission. A later native ME fluid route and a local route cannot both fund the same operation.

Example 8 × 250 mB from 1,500 mB allows six operations if partial batches are enabled. With all-or-nothing selected, wait for another 500 mB and consume nothing. Shared quotas default to advisory. Hard stock remains inaccessible to unrelated orders, manual export and other districts until explicit release.

## 7. Dispatch and computation

Filter candidates by recipe qualification, fresh state, rights, loaded routes, actual input lots, output room, voltage, shared power headroom, heat margin and maintenance status. Rank feasible lines by predicted finish including queue, processing and transport. Break ties by stable ID. Assign bounded lots, decrement shared limits after every assignment and recalculate only uncommitted work. Never count one physical lane twice. If a required safety signal is stale, block automatic routing through it. Rebalance on material change with hysteresis, never migrate an active operation.

Player marks urgent capacity per process. Lend idle lanes one operation at a time. When an urgent job arrives, stop lending and reclaim after the current operation drains. Display earliest reclaim time or unavailable if a lane is blocked. Urgency never bypasses safety, physical reservations, voltage or budgets. D02 fairness applies to ordinary capacity.

IPU is a powered service budget per scheduling interval. Player sets app shares and queue priorities. Reject guaranteed shares above installed capacity. If capacity drops, prorate shares, give rounding remainders by rotating priority and lend unused slots. Age eligible work within each app. No unbounded queues. With zero IPU suspend planning, forecasts and new automation. Local safety, ledger integrity and active D02 processing remain independent. IPU, EU, device count and ME CPU availability are separate constraints.

## 8. Dashboard and tests

Display five linked views by default. District flow shows measured transfers and unavailable links. Orders show delivered/target and ETA range. Deficits show free, held and inbound. Utilities show real EU, temperature and service state. Bottlenecks show evidence and a suggested action requiring explicit acceptance. Do not infer configurable role layouts from this vote. Use EN/RU/DE and units, icons plus text. Requests limited to 16 rows, 120 chart points and 16 KiB per response by default. Scan dirty indexes in bounded round-robin steps. No global inventory scans per tick, forced chunks, trusted client NBT or world writes off server thread.

First acceptance requires a real ME storage network and CPU, one supported pattern, actual server authorization, receipt, a duplicate-click test and restart without resubmission. Full acceptance requires actual client and dedicated tests, survival sourcing, optional-mod absence, GTNL coexistence, crash matrix, ownership races, migration and measured performance. No PO manual QA. Report unsupported operations and leave unfinished gates open.
