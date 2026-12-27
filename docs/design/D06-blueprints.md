# D06 · Blueprint exchange and acceptance fixtures

[Design](D06-industrial-architect.md) · [Tasks](D06-backlog.md)

## Proposed portable format v1

Data-only UTF-8 JSON manifest plus bounded local geometry pages. Use local coordinates and stable local keys. Snapshot and execution journal remain separate and private. A draft contains no resource ownership. Export a canonical digest over the manifest and page digests for integrity. Never infer permission from a digest.

| Field | Required semantics |
|---|---|
| formatVersion, dependencies, units | Schema, required mod/adapter versions, tick basis, fluid units and compatibility |
| bounds, origin, transform, locks | Local footprint, relative keep-out volumes, supported rotations, pins and clearances |
| palette, cells, sections | Registry references, allowed metadata, substitutions constrained by role, orientation adapters |
| materials, phases | Itemized gross counts, temporary components, recovery assumptions, phase DAG, prerequisite technology and acceptance predicates |
| ports, networks | Local port references and faces, EU, ME, item, fluid and cooling routes, capacities and failure domains |
| production | Recipe fingerprints, physical stages, filters, disabled declarative rules, no active orders |
| robotics | Route geometry, charging berths, corridors, service and landing volumes, no robot identity |
| simulation | Scenarios, explicit synthetic starting conditions, seeds, horizons, expected metrics, tolerances, model provenance |

Never export live inventories, real balances, stored EU, runtime identities, owner/claim information, ME security data, credentials, arbitrary tile NBT or executable programs. Imported rules remain disabled and unbound even after a successful placement. Require local review, remapping and new permission checks before enablement. Permit loops in material routes per D02, reject cycles in construction dependencies.

Import into a detached preview. Validate bounds before allocation, reject duplicate keys and overlapping writes, out-of-volume targets, missing pages, unsupported versions, invalid orientation transforms and unknown action types. Initial page cap 4,096 cells, manifest cap 1 MiB, total decoded project cap 32 MiB. Larger cities use independently bounded district manifests with an indexed parent. No recursive includes or automatic remote retrieval. Check cumulative limits. Unknown required parts block execution, unresolved cosmetic roles may be remapped with review. Rotate geometry, port faces, attachments, access paths and robot volumes together. Recompute local BOM, gates, permissions, metrics and simulations after import or substitution. Imported expected values are references only.

## Placement intent

Bind project digest, world dimension, approved phase, step key, actor capability, lease epoch, local-to-world transform, expected existing state, required part lot, target state, dependencies and verified receipt. Compare both source and target snapshots before each change. A matching preexisting block is credited as already present before reservation, never as an item manufactured by this step.

1. Acquire the step lease, reserve actual input and return capacity. Verify no supported inventory or work is stranded.
2. Persist intent and revalidate actual protection and placement semantics on the server thread.
3. Use the supported placement path. Verify resulting block, orientation and any certified port state.
4. Settle exactly the supported debit and issue a durable receipt. On interruption compare custody, world state and journal. A matching block after an uncertain write alone cannot establish who placed it. Quarantine uncertainty and stop dependent steps.
5. Demolition uses separate authorized steps with measured returns. Never award forecast drops. Log actual recovered equipment, preserve unique custody and invalidate obsolete work.

## Acceptance fixtures · synthetic, not pack statistics

### A. Survey and grading

A 3 × 3 plot with occupied top Y values [62,63,64,63,65,62,64,63,63] has solid compatible foundations beneath each column. Target finished top Y=63. With adequate clearance, cut 4 blocks and place 2 fill blocks. At Y=64 cut 1 and fill 8. Fill figures assume continuous support through the full difference. Pin the Y=65 column and block either flattening plan until its footprint changes. Hide a column and show incomplete coverage instead of an exact quote.

### B. Future output

A synthetic recipe completes one plate per 12 ticks. A continuously paid lane can make 100/min. Eight existing modules yield at most 800/min. At four bays per section a 1,000/min target needs at least ten productive bays in three sections. Two more lanes suffice only if inputs, power and cooling remain available. At 90% tested sustained utilization the same target needs ceil(1000/90) = 12 lanes. A three-section design with one utility bay has only eleven productive bays and reaches 990/min at that utilization. Report a 10/min gap. Propose moving the utility to a valid separate location or adding another section. A future higher-tier module must list missing gates.

### C. Reconstruction comparison

Synthetic steady line has 10 evenly synchronized lanes completing one item each per 12 ticks. The floor is 800 newly produced plates per rolling minute. Each stage below lasts at least one full minute. The reference runs 10 lanes.

| Alternative | Offline lanes | Temporary lanes | Minimum output/min | Fixture temporary cost | Eligibility |
|---|---:|---:|---:|---|---|
| Whole four-lane stop | 4 | 0 | 600 | 0 temporary lanes | Reject, short 200 |
| Two independent pairs | 2 | 0 | 800 | 0 temporary lanes, two work windows | Pass only with independent isolation |
| Four-lane stop with bridge | 4 | 2 | 800 | 2 temporary lanes, one work window | Pass once bridge is proven |
| Full production bridge | 4 | 4 | 1,000 | 4 temporary lanes, one work window | Pass if utilities also fit |

Temporary cost here counts additional modules only. In the UI show actual temporary BOM, route cost, outages and recovery. For a separate boundary test stop the whole line for the last 180 ticks of minute one and first 180 ticks of minute two. Aligned minutes each show 850, but a rolling window spanning the outage gives 700. Reject against 800. Shipping 100 stock items cannot restore the production metric.

### D. Resilience and robot bridge

Duplicate two pipes on one pump and trigger a pump outage. Both routes lose flow. Mark shared dependency and simulate D03 heat before any trip. Add a separately powered, independently pumped route with sufficient rated flow, verify transfer delay and remeasure. A decorated gallery blocking the only robot approach must fail the service-access check. An alternative with a second clear route may pass.

Issue one RT05 scan and one RT04 placement on a disposable authorized site. Cancel before debit, change the cell after preview, revoke claims and inject restart after placement before receipt. Expect zero duplicate debits, no second actor, no unauthorized replacement and explicit reconciliation when provenance is ambiguous.
