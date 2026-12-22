# D12 · Industrial Autonomy | Design 1.0

[Policy examples and acceptance scenarios](D12-scenarios.md) · [Delivery queue](D12-backlog.md) · [GDD](../GDD-1.0.md)

Future roadmap 0.9, following planetary integration. Preserve the active MV handoff. The ten decisions are fixed for this draft. Profile names, thresholds, scoring, level conditions and example numbers are proposed defaults. No new technology tiers or external AI dependency.

## Product contract

| # | Decision | Observable outcome |
|---|---|---|
| 1 | Goal templates with custom metrics | Set throughput, stock or bottleneck relief with measurable success and a deadline |
| 2 | Editable district presets | Inspect and override each permission, see its effective value and reason |
| 3 | Reuse and resize approved blueprints within rules | Show permitted dimensions, simulate each placement and reject changes outside the approved envelope |
| 4 | Five categories of project limits | Enforce named ME inputs, peak and cumulative energy, robot use and growth, territory and demolition, downtime and output floor |
| 5 | Scarcity policy per resource group | Allocate only remaining stock after critical service and protected reserves |
| 6 | Staged district reconstruction | Run authorized phases with checkpoints and a funded recovery path |
| 7 | Lost ME link | Retask eligible local lines for critical services within D11 profiles |
| 8 | Two consecutive production misses | Freeze expansion, diagnose and propose a corrected plan for review |
| 9 | Single colony rating 0–5 | Show achieved level and missing conditions for the next |
| 10 | Decision history and return summary | Explain alternatives, spending, results, stop and recovery controls and changes during absence |

## Goal editor and execution path

Pick an authorized district or colony, product or resource group, objective, unit, measurement boundary, threshold, observation window, deadline and allowed actions. Show current baseline, freshness, conflicts, remaining limits and next evaluation. Reject undefined units, empty scopes, stale baseline, impossible bounds and targets incompatible with original progression. Save a draft without execution rights. Custom metrics are server-registered counters with selectable parameters, never arbitrary player code.

- Throughput uses completed useful units at one boundary per game minute. Exclude storage movements and returns. Include idle time.
- Stock uses physically available eligible inventory less outstanding claims. Lower and upper thresholds prevent repeated starts around the target.
- Bottleneck relief uses a measured blocked-time fraction for a named line, with minimum useful output so shutting down the line cannot count as success.

Lifecycle: draft → validated → proposed → authorized → executing phase → measuring → satisfied or review required. Blocked, suspended, recovering and cancelled are distinct states. Revalidate before each dispatch. Maintain a satisfied goal only when explicitly configured. Cooldowns and finite phase, retry and copy limits prevent unlimited growth. Child tasks inherit the parent's remaining constraints. Children cannot authorize more children outside those limits.

The server snapshots permitted D01 telemetry, D04 stock and queues, D05 fleet, D06 geometry and D11 site state. Enumerate bounded options such as rescheduling, retasking a compatible idle line, repeating a section or rebuilding a permitted area. Include no action. Eliminate unsafe options before comparing results. D06 simulates production, failure and recovery for structural variants. Keep the GDD candidate score as a tuning option: 5B + 3R − 2C − 2E − T using comparable normalized benefit, reliability, cost, energy and time. Break ties by fewer destructive actions then stable ID. Log values and rejection reasons. If information is insufficient, report what is missing. Run only bounded calculations on immutable snapshots off thread. Commit world mutations on the server thread after revalidation.

## Permissions

GDD capability gates remain L0 observation, L1 rules, L2 operations, L3 proposals and L4 autonomous execution. Proposed district presets are Observe, Advise, Operate, Expand and Rebuild. Each is a starting list of toggles. Show toggles for telemetry, proposal, dispatch, recipe changes, stock withdrawals, robot assignment, fleet growth, blueprint reuse, resizing, placement, relocation, dismantling and emergency local retasking. Default deny unknown actions. Fleet growth and demolition require explicit grants.

Effective authority is the intersection of unlocked capability, current owner and district rights, host control lease, blueprint rules, approved area, goal envelope and applicable server limits. Deny wins, including local exclusions. No preset, colony rating, wonder or optional agent can elevate rights. Recheck live ACL and policy revisions before every mutation. Revocation cancels queued writes and stops new steps. Settle existing native work safely under its original custody. Require fresh authorization for any recovery mutation outside current rights.

Blueprint consent records version hash, module repetition rules, min/max dimensions, transforms, sockets, allowed materials, copy count and site bounds. A month-old grant can still work if all remain valid. An exact-copy grant never implies resizing. Simulate the actual variant and the combined impact of simultaneous jobs. Changed terrain, incompatible revision or a new protected cell invalidates the affected plan. No automatic size extrapolation, recipe edits or unapproved expansion.

## Budget and dispatch

| Constraint | Admission and settlement |
|---|---|
| AE2 items and fluids | Cap each exact authorized key and allowed D07 substitutes. Use D04 holds and measured deliveries. Never expose protected stocks |
| EU/t and EU | Check concurrent worst-case draw plus service headroom separately from cumulative metered cost. Reject either excess |
| Robots and fleet growth | Count leased robots plus pending assignments separately from commissioned and queued new units. Preserve D05 emergency reserve |
| Space and demolition | Validate every affected cell including routes and staging against permitted volumes, exclusions and dismantling limits |
| Downtime and output | Check per-line and district floors, maximum planned service interruption and actual accumulated interruption across phases |

Reserve forward and recovery resources together. Remaining = limit − settled − outstanding holds. Settle each receipt once. Release only verified unused custody. Do not reset on reload, cancellation or plan revision. D04 retains IPU scheduling and quotas. D12 adds no separate mandatory project IPU budget. Missing compute postpones decisions.

Group policies operate after mandatory safety allocations and existing D04/D11 protections. Examples: equal split, earliest deadline, avoid largest measured lost output, or a fixed ratio. Resolve overlapping groups by explicit key then configured priority. Ambiguity blocks contested dispatch. Use stable ties and carry rounding remainders between windows. A failed multi-input reservation releases all uncommitted holds. No physical item may be allocated twice.

## Operational safeguards

Construct the bypass first, verify load, drain the old section, move only authorized components, verify utilities, switch traffic and measure before retiring the bypass. Persist phase ID, desired and observed structure, inventory custody, leases, funds and recovery instructions at each boundary. On a fault stop dependent jobs and route through a verified fallback. Restore only from actual available equipment. When the fallback cannot be proven safe, isolate the section and ask the owner to review. Never restore a world snapshot over new player changes.

On D11 disconnection suspend remote dispatch, construction and new expansion. Within each shop's outage profile permit only previously authorized, locally funded recipe changes for essential services. Respect safe-stop and finish-only profiles, local reserves, D03 limits and native requirements. No new modules or fleet growth. D11 unloaded execution remains restricted to prepaid batches, with no new decisions. On reconnect reconcile custody and measurements before resuming. Recheck whether restoring the previous recipe is still safe.

For each expansion compare actual output to the frozen prediction for the same scope, phase and operating conditions in complete consecutive non-overlapping windows. Count a strict shortfall on valid unrounded measurements. Equal or better resets the streak. Missing or invalid evidence suspends the decision and breaks continuity. Do not change the forecast mid-evaluation. Persist observations and streak across restart, deduplicate window IDs. Two misses freeze further expansion for the goal, preserve safe operation, diagnose and present a corrected proposal. Require explicit approval before resuming expansion. No automatic corrective experiment or silent retry. A hard safety violation stops immediately, including in the first window.
