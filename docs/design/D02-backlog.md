# D02 — Modular Manufacturing implementation backlog

**Document version:** 1.0, 14 December 2026 (Asia/Bangkok).  
**Status of every task below:** PLANNED. No D02 game implementation, passing test or completed task is claimed by this document.  
**Target:** GTIE 0.3 manufacturing workstream after the existing 0.1 and required D01 gates.

Companions: [D02 specification](D02-modular-manufacturing.md), [32-module catalog and compatibility evidence](D02-module-catalog.md), [GDD 1.0](../GDD-1.0.md), [pinned D01 specification](https://github.com/Defou1ts/GT-Industrial-Evolution/blob/ca9b87620a992c80b0de1560d6ab15227b5b3424/docs/design/D01-industrial-districts.md).

The active `codex/gtie-mv` developer continues its current MV task and gates. This backlog does not interrupt it or authorize concurrent writers on that branch. Read the current HANDOFF and actual HEAD before starting engineering; never reset an advancing branch to the baseline cited in D02. No automatic merge, release, deadline change or automation change is requested.

## Delivery shape

Nine epics, **60 bounded work items**. Each row should normally fit one focused engineering session (roughly 2–8 hours once prerequisites exist), not a guarantee of elapsed time. A discovered unknown API or unproven crash boundary becomes a separate investigation/fix before the implementation row is marked complete. A task never finishes with a permissive mock where the real adapter is required.

The first playable slice is **one HV Fabrication plant, one physical section, one Bender module and one Wiremill module, two actual lanes, finite owned buffers, real EU, original recipe semantics, persistence and a small local UI**. It does not require all 32 modules, a complete SCADA editor, an AE2 adapter, or an IPU system. This is an increment inside D02, not a claim that the entire D02 release is complete.

One installed processing module supplies exactly one running operation slot. No tier, CPU, controller upgrade, quantity order, helper batch mode, or sub-tick multiplication creates additional lanes. Extra power can supply existing lanes; insufficient power limits the active subset. Same recipe, tier and operating conditions have the same baseline EU/item, duration and output semantics in all compatible configurations.

### Evidence rule

Every implementation task supplies changed paths, commit SHA, exact automated command/scenario, result and remaining limitations. `unit` = domain assertions; `integration` = real pinned GT/Forge objects; `world` = automated disposable game-world fixture with real blocks, inventory/EU accounting and restart where specified; `client` = actual client interaction/screenshot or captured UI state. Compilation is never a substitute for these proof types. No player manual testing is required.

## Epics

| Epic | IDs | Purpose |
|---|---|---|
| A. Contracts and compatibility | MM-001–003, MM-056 — 4 tasks | Lock lane semantics, source profiles and durable storage design |
| B. First physical factory | MM-004–008 — 5 tasks | Registry, complete physical BOM, identities and owned storage |
| C. Real processing and persistence | MM-009–016 — 8 tasks | Finish the first safe two-module vertical slice |
| D. Internal production routes | MM-017–021 — 5 tasks | Finite local flow, including real recycling cycles |
| E. Orders and priorities | MM-022–026 — 5 tasks | Manual and bounded demand modes |
| F. Reconstruction and upgrades | MM-027–030, MM-057 — 5 tasks | Physical changes and the externally specified D03 thermal prototype |
| G. SCADA and district integration | MM-031–034 — 4 tasks | Local screen first, complete editor after routing |
| H. Families and 32-module catalog | MM-035–048, MM-058–060 — 17 tasks | Verified catalog batches and separate dynamic-backend adapters |
| I. Product acceptance | MM-049–055 — 7 tasks | Conservation, parity, multiplayer, migration and full-pack evidence |

## A. Contracts and compatibility

| ID | Task | Depends on | Acceptance and proof |
|---|---|---|---|
| MM-001 | Freeze D02 contracts and schema sketch | D02 decisions | Named plant/section/module/recipe/job/buffer identities; one lane/module; approved choices separated from provisional limits; D01 command authority and pause semantics stated. Reviewable domain state diagram and invariants, no API invented. |
| MM-002 | Verify Bender and Wiremill against the pinned upstream | MM-001 | Resolve real maps, lookup semantics, non-consumable selectors, voltage/duration/overclock and physical reference machines. Record tag/SHA, source paths and a deterministic pair of fixture recipes; tests compare original inputs/outputs without mutating recipes. |
| MM-003 | Record support matrix for all 32 modules | MM-001 | Each catalog row names exact map, reference behavior, recipe-specific gates and supported/blocked metadata. Explicitly exclude unpackager dynamic matching and distillation-tower semantics from D02. Unknown semantics remain blocked with an actionable reason. |
| MM-056 | Establish the persistence and energy-coupling ADR before resource writes | MM-001, MM-002 | Verify the authoritative PlantRuntimeStore arrangement, actual WorldSavedData write behavior, runtime byte/decode caps and coupling to separately stored GT EU, physical ports and external/player inventories. Define coherent snapshots, compaction/idempotency retention and quarantine on ambiguity; active/unresolved records cannot be discarded. Record rejected alternatives and fault boundaries with source evidence and a focused storage probe. This ADR is mandatory before MM-007 or MM-012 implements resource writes; a generic journal does not establish cross-file atomicity. |

## B. First physical factory

| ID | Task | Depends on | Acceptance and proof |
|---|---|---|---|
| MM-004 | Register the first controller, section parts and two module blocks | MM-001 | Stable gtie registry keys; no old MTE/quest ID changed; collision check rejects reused IDs; EN/RU/DE names; dedicated class loading works. Registry integration test. |
| MM-005 | Build the complete bounded geometry and generated BOM | MM-004 | Follow the core/section/cap grammar, initially 5 × 5 × 8 for one section. Generate exact coordinates and counts for every casing, window, power/data replacement, isolation boundary, mandatory input/output buffer assembly and accessible port. Both mandatory buffer assemblies and their ports are physically built outside the four production bays; no unbuilt controller storage substitutes for them. Rotations, repeated sections, overlap and no-force-load behavior are checked by a structure fixture. Survival formation stays blocked until the coordinate/BOM mapping is complete. |
| MM-006 | Assign one authoritative plant/section/module identity | MM-004, MM-005 | A module cannot belong to two plants; copied identity, moved block, overlap and stale loaded state fail closed. Owners/claims checked on the server. Identity and world-change tests. |
| MM-007 | Implement finite owned input, output and work buffers | MM-001, MM-006, MM-056 | Use the reviewed single-authority storage boundary. Buffers correspond to actually installed assemblies; exact item keys include supported metadata/NBT; fluids retain distinct identities and units. Enforce capacities, real stack limits, runtime byte limits and reservation ownership before growth; no truncation, voiding or hidden unlimited buffer. Simulation cannot mutate contents. Unit conservation tests and real physical-port inventory tests. |
| MM-008 | Make the first plant and two modules craftable | MM-002, MM-004; EXT-D01-CONTENT | Actual GTNH ingredients and original gates; no cheaper fallback for missing dependencies; survival output and NEI visibility verified. First component recipes are registered uniquely and use original machines to bootstrap. |

## C. Real processing and persistence

| ID | Task | Depends on | Acceptance and proof |
|---|---|---|---|
| MM-009 | Execute one original Bender/Wiremill recipe per physical module | MM-002, MM-006, MM-007 | Uses the real original map; selector/catalyst semantics preserved; one module has one current operation; wrong tier or unsupported requirement yields a reason. Integration parity fixture compares output, duration and recipe EU. |
| MM-010 | Reserve inputs and complete to reserved owned outputs | MM-007, MM-009 | Atomic internal transition reserve→consume→running→completed output. Worst-case output capacity reserved; no partial input loss on failed admission. Chance outcomes, where supported later, are chosen once and persisted rather than rerolled after reload. Fault/state-machine tests. |
| MM-011 | Pay real EU for only admitted running lanes | MM-009, MM-010 | Total draw includes documented controller overhead; no power pooling into voltage bypass, negative/overflow arithmetic or free progress. Insufficient EU pauses the specified set deterministically. Real GT energy-hatch fixture and per-tick ledger. |
| MM-012 | Save one authoritative execution snapshot | MM-006, MM-010, MM-011, MM-056 | Implement the reviewed PlantRuntimeStore with versioned job/progress/reservation/result state; physical ports and D01 identity records cannot persist a second live copy of contents. Validate limits before allocation and before accepting resources; retain malformed/future originals and lock writes. No restored transient loaded/powered truth. Save/restore across two JVM launches preserves accounted state and follows the ADR for coupled EU or external ambiguity. |
| MM-013 | Reconcile unload, unform, power loss and forced shutdown | MM-005, MM-012 | No elapsed-time catch-up, no output replay, and no second physical executor on reload; stopped state retains owned resources. Automated interruptions at each state boundary prove conservation or explicit quarantine. |
| MM-014 | Define the external-port durability boundary | MM-007, MM-012 | Native IInventory/fluid endpoints are not assumed crash-atomic. Supported ports expose a verified acknowledgement/reconciliation contract; ambiguous operations are quarantined, not replayed blindly. Fault fixture injects failures before/after actual transfer. Unsupported external adapters stay unavailable. |
| MM-015 | Demonstrate the first HV two-module slice in a real world | MM-008–014, MM-016, MM-031 | Actual assembled factory, physical EU connection, finite inputs, two simultaneously running modules, correct outputs, blocked-output pause and save/restart. Scripted world/client evidence with exact quantities; no fixture substitution for the core GT adapter. |
| MM-016 | Disable implicit extra parallelism in GT helpers | MM-009, MM-011 | Helper batch mode and sub-tick amplification cannot yield >1 operation per physical module per admitted operation. Boundary tests below/at/above one tick, low-duration recipes, overclock caps and large amounts prove no hidden lanes or rounded-up free work. |

## D. Internal production routes

| ID | Task | Depends on | Acceptance and proof |
|---|---|---|---|
| MM-017 | Model typed route graphs and validate edits | MM-007, MM-015 | Nodes reference real ports/buffers/modules; item and fluid edges are distinct; stable IDs and bounded nodes/edges. Reject unknown nodes, incompatible port types, unsupported/disconnected physical paths and exceeded limits. A material cycle alone is not invalid. Pure validator tests cover cyclic and acyclic graphs. |
| MM-018 | Transfer between owned buffers atomically | MM-010, MM-017 | Each bounded transfer consumes and credits equal quantities in one authoritative frame; resource type/NBT respected; full output blocks transfer; no world-wide or cross-plant transport. Internal fault and partial-quantity tests. |
| MM-019 | Add filters, branching and deterministic allocation | MM-018 | Resource filters, branch priority and fair round robin are deterministic; reserved output cannot be stolen; changing routes cannot double-allocate a stack. Contention tests with two producers and two consumers. |
| MM-020 | Apply route patches with revision checks | MM-017, MM-019 | Preview plus confirmed patch, bounded payload, owner/role check, stale revision rejects without partial application; running work keeps its bound buffers until drained. Concurrent-editor server tests. |
| MM-021 | Support bounded material cycles and diagnose deadlock | MM-017–020 | Recycling, catalyst return and by-product cycles are allowed through actual finite buffers and valid physical paths. Every hop spends the shared boundary/per-tick budgets; output transferred or created at tick t is unavailable to another hop until tick t+1. A loop with no initial material remains starved instead of inventing contents. Reject unsupported paths or exceeded limits, not cycles as a class. Show closed-cycle/full-buffer deadlocks without clearing inventories or recursively generating jobs. Loop, starvation, backpressure and reload fixtures. |

## E. Orders and priorities

| ID | Task | Depends on | Acceptance and proof |
|---|---|---|---|
| MM-022 | Add bounded persistent production orders | MM-012, MM-017 | Explicit authorized recipe/output, requested amount, priority, eligible modules, queue cap and stable request ID. Duplicate request does not duplicate demand; no automatic request for arbitrary unknown maps. Unit and persistence tests. |
| MM-023 | Arbitrate manual and order-driven section modes | MM-022 | Manual recipe lock and automatic queue mode coexist per module/section; switching waits for an operation boundary; safety/local stop outranks demand. No task silently takes a manually reserved module. Policy tests. |
| MM-024 | Schedule priorities without creating processing lanes | MM-011, MM-016, MM-023 | Bounded candidates per tick, stable tie break, documented starvation policy; active count ≤installed eligible module count. CPU/IPU cannot multiply lanes; power shortage reduces admissions. Load and contention tests. |
| MM-025 | Account for batch size, coproducts and chance outputs | MM-010, MM-022, MM-024 | Quantity order explains exact deterministic batches and permitted excess. Probabilistic target semantics and attempt/material budget are explicit; coproducts count once and remain owned. No infinite retry toward an impossible output. Fixture accounting and UI text checks. |
| MM-026 | Cancel, retry and acknowledge partial orders safely | MM-012, MM-023–025 | Cancellation stops new admission, preserves in-flight result, releases only unused reservations; retries reuse job IDs; late acknowledgements cannot re-deliver. Save/restart and message replay tests. |

## F. Reconstruction and upgrades

| ID | Task | Depends on | Acceptance and proof |
|---|---|---|---|
| MM-027 | Isolate and drain a section before editing | MM-013, MM-020, MM-026 | No new admissions in isolated section; jobs finish or pause per contract; settings, fluids and output remain owned. Other validated sections may continue if shared structure/utility requirements remain valid; otherwise explain whole-plant pause. World tests. |
| MM-028 | Swap a complete physical module | MM-006, MM-027 | Authorized replacement consumes the real new module and returns only the real old module; unique identity rebuilt correctly; no item drop carrying duplicate work state. Failed swap rolls back or locks for recovery. Fault and inventory conservation tests. |
| MM-029 | Replace module components individually | MM-028 | CPU, actuator/tool or other approved socket only accepts compatible components; no tier/capability increase without physical part and prerequisites; running recipe cannot change mid-operation. Component acceptance and downgrade tests. |
| MM-030 | Implement physical specialization tradeoffs | MM-003, MM-029 | Explicit profiles change approved physical capacities/service access/layout or verified operating limits, not free recipe EU/duration/output multipliers. Same baseline recipe/configuration parity; documented benefit and cost per variant. No unverifiable heat-efficiency promises before D03. |
| MM-057 | Implement the bounded thermal prototype approved in D03 | MM-011, MM-013, MM-030; EXT-D03-THERMAL | Use the actual D03 thermal/service decisions, coefficients, coolant/resource requirements and safe-stop/recovery rules; expose real heat state and paid behavior for GTIE equipment only. No invented coefficients, cooling bonuses or free heat-recovery energy. Add reproducible heat/power/resource-balance and stop/resume fixtures plus client diagnostics. Its external dependency remains unresolved until D03 is specified; an attempted start must be reported BLOCKED, and a neutral development thermal fixture cannot satisfy the 0.3 release gate. |

## G. SCADA and district integration

| ID | Task | Depends on | Acceptance and proof |
|---|---|---|---|
| MM-031 | Add the minimal local status and manual recipe screen | MM-006, MM-007, MM-009, MM-011 | Real module count, current recipe, inputs/outputs, EU and stop reason; owner-checked manual recipe selection; no fabricated values on unloaded/stale state. Dedicated container and actual client checks. Used in the first slice. |
| MM-032 | Build the complete SCADA production diagram | MM-020, MM-023, MM-025, MM-031 | Move/select nodes, connect typed ports, preview/apply routes, inspect queues and buffers, distinguish configured/running/blocked state. EN/RU/DE labels; bounded graph paging and interaction evidence. It is an operating diagram, not a new 3D architect. |
| MM-033 | Publish exact D02 events to D01 analytics | MM-010, MM-012, MM-032; EXT-D01-EVENTS | Measured start/complete/consume/deliver, module/plant identity and coverage; no double count through faces/routers; installed vs eligible vs active lanes separate. Controlled two-stage line reproduces known totals and a known blockage. |
| MM-034 | Enforce UI/remote control permission and payload budgets | MM-020, MM-026, MM-032, MM-033; EXT-D01-ACCESS | Roles/claims, distance/session checks, bounded packet size/rate, stale revisions and unauthorized module/buffer visibility rejected; no new permissive ACL. Local control remains available under stated D01 network-loss policy. Server/client abuse fixtures. |

## H. Families and catalog

The final catalog proposed by the lead is Fabrication 11, Refinery 11, Ore 6 and Advanced 4 = **32 module types**, counting the first Bender and Wiremill. Nexus is the fifth factory family, reusing a specifically qualified Fabrication+Advanced subset; it does not invent universal maps or duplicate module type counts. The ten catalog tasks MM-039–048 add the other 30 module types. MM-058–060 are separate backend-adapter tasks, not extra process types. A data batch is valid only after its adapter requirements are proven; an unsupported special case is a blocker, not an invitation to ignore metadata.

| ID | Task | Depends on | Acceptance and proof |
|---|---|---|---|
| MM-035 | Add the Refinery physical family profile | MM-003, MM-005, MM-007, MM-018, MM-027 | Real family-specific section/port compatibility and fluid capacities; no Distillation Tower or Large Chemical Reactor semantics borrowed from shared maps. Formation and empty/filled-state persistence fixture. |
| MM-036 | Add the Ore Processing physical family profile | MM-003, MM-005, MM-007, MM-027 | Ore-module compatibility and input/byproduct buffer topology; no free ore yield or automatic chance increase. Structure, capacity and output-block fixture. |
| MM-037 | Add the Advanced Manufacturing profile and environment gate | MM-003, MM-005, MM-012, MM-027 | Actual original cleanroom/environment requirements verified per recipe, including changes while running; no generic tier check used as a replacement. Family can remain blocked where the upstream gate cannot be proven. Integration fixture. |
| MM-038 | Add the Nexus qualified mixed-fabrication profile | MM-003, MM-027, MM-037 | Explicit approved F+A compatibility list, actual sections/modules/energy, same recipe requirements and one lane/module; R/O processing remains in its specialized families. No multiplier or universal-map fallback. Mixed-family qualification fixture. |
| MM-039 | Add compression, extrusion, hammering and lathe modules | MM-003, MM-016, MM-028 | Four original maps bound individually; real gates, module construction costs, reference parity, translations and original assets. Each module has one successful and one rejected recipe fixture. |
| MM-040 | Add cutting, forming press, furnace and alloy-smelting modules | MM-003, MM-016, MM-028, MM-058, MM-059 | Four verified bindings; preserve tooling, recipe lookup and source-specific input semantics. Forming Press and Furnace require their separate certified backend adapters; no generic fallback or silent omission of dynamic subtypes. Same per-module artifact and regression contract as MM-039. |
| MM-041 | Add packager and fluid extraction/heating/solidification modules | MM-003, MM-016, MM-035 | Four bindings with strict molds/containers/fluids and no unpackager dynamic matching. Fluid conservation and empty/full output tests alongside recipe parity. |
| MM-042 | Add mixer, electrolyzer and centrifuge modules | MM-003, MM-016, MM-035 | Bind only mixerRecipes, electrolyzerRecipes and centrifugeRecipes. Preserve all item/fluid/container outputs and selection/catalyst metadata of those exact basic maps. No non-cell/multiblock variant or equivalent-looking map substitution. Deterministic/chance behavior follows the certified reference. Three positive and rejection fixture sets. |
| MM-043 | Add chemical reactor, distillery and chemical bath modules | MM-003, MM-016, MM-035 | Three exact maps; do not reinterpret LCR or tower requirements; gas/fluid/coproduct retention and blocked-output behavior verified. Recipes needing unimplemented special semantics stay visibly unsupported. |
| MM-044 | Add autoclave and fermentation modules | MM-003, MM-016, MM-035 | Two exact maps, real fluid/catalyst/chance semantics with bounded operation outputs and persisted outcomes; no fabricated deterministic yield. Original recipe parity and restart fixture. |
| MM-045 | Add macerator, ore washer and thermal centrifuge modules | MM-003, MM-016, MM-036 | Three bindings preserve original quantities, byproducts, water/other inputs and chance results; no duplicated main output or automatic yield bonus. Multi-stage ore fixture. |
| MM-046 | Add sifter, electromagnetic separation and extractor modules | MM-003, MM-016, MM-036 | Three bindings with worst-case result capacity and correct selected material/metadata; original probabilities, no RNG reroll after restart. Per-map parity and bounded output test. |
| MM-047 | Add assembler and circuit assembler modules | MM-003, MM-016, MM-037, MM-060 | Two exact maps with original voltage, cleanroom and original prerequisites; preserve circuit/selector distinctions and the separately certified Assembler dynamic-NBT behavior. This is not an Assembly Line replacement. Gate-positive and gate-negative actual GT fixtures. |
| MM-048 | Add laser engraving and polarizer modules | MM-003, MM-016, MM-037 | Two exact maps, non-consumable lenses/tooling and original recipe predicates; no cloning catalyst or broad material conversion. Per-module parity, rejection and input-accounting tests. |
| MM-058 | Certify FormingPressBackend dynamic naming/security/NBT behavior | MM-003, MM-012, MM-016, MM-028 | Pinned backend/host comparison covers generated recipes and naming/security/NBT state. Preview and repeated eligibility checks operate on certified immutable copies, never mutate live items or generate reusable side effects. A committed operation records its concrete semantic fingerprint/outcome once; reload and retry cannot regenerate or clone it. Include positive, malformed-NBT, repeated-preview and restart fixtures. |
| MM-059 | Certify FurnaceBackend smelting-registry behavior | MM-003, MM-012, MM-016, MM-028 | Resolve the dynamic furnace result from the actual pinned smelting registry under the certified host profile. Preserve inputs/output/NBT, selected operating point and lookup/cache invalidation on input/registry changes. Never substitute the EBF map or a guessed static recipe. Compare real original-host results; test changed registry semantics, unsupported input, safe preview and reload fingerprint mismatch. |
| MM-060 | Certify AssemblerBackend dynamic printed-page/NBT behavior | MM-003, MM-012, MM-016, MM-037 | Preserve the original dynamic NBT propagation and cache restrictions while separately enforcing the host environment/recipe gates. No live-input mutation or duplicated result from preview, repeated lookup or restart. Record a committed semantic fingerprint and exact result; test distinct input NBT, forbidden cache reuse, invalid environment and changed semantics after reload. |

## I. Product acceptance

| ID | Task | Depends on | Acceptance and proof |
|---|---|---|---|
| MM-049 | Exercise conservation across every execution fault boundary | MM-013, MM-014, MM-018, MM-026, MM-028 | Reserve, input debit, EU debit, progress, completion, internal move and external acknowledgement fault cases; no duplicate output/retry and no silently discarded owned resources. Ambiguous external state enters the documented quarantine; report limits honestly. |
| MM-050 | Run the full module parity and amplification matrix | MM-039–048, MM-016, MM-025, MM-030 | All 32 bindings have recorded supported gates, exact deterministic cases, statistical/reference chance cases where appropriate, non-consumables and no hidden batch/sub-tick lanes. Global original-recipe registry remains unchanged except permitted new GTIE construction entries. Include an original-machine-line versus GTIE-line comparison of setup effort, port count, recipe changeover, output blockage, construction materials, footprint and actual EU. If engineering value is weak, revise layout/buffering/interaction explicitly; do not conceal a recipe or yield bonus. |
| MM-051 | Verify dedicated multiplayer ownership and reconstruction | MM-028, MM-029, MM-034, MM-038 | Two authorized/unauthorized players exercise overlapping plant claims, edit races, ownership change and section replacement. Rejection leaves resources and jobs unchanged; no shared buffer disclosure. Real dedicated fixture. |
| MM-052 | Verify old worlds, cold restart and chunk boundaries | MM-012, MM-013, MM-038, MM-048 | Existing v0.1/v0.2 data survives; D02 migration is additive; partial plant loading never force-loads; cold restarts retain running work and routing revisions exactly. Historical/invalid/future fixtures and rollback evidence. |
| MM-053 | Add D02 quest branch using actual game events | MM-015, MM-021, MM-026, MM-028, MM-033 | Retrieve craftable plant, form section, run two lanes, route a real intermediate, complete order, safely swap module; optional extra families. Stable IDs, EN/RU/DE and rewards without bypass; behavior tasks cannot pass by manual Detect. |
| MM-054 | Profile limits and scheduling under representative load | MM-024, MM-032, MM-038, MM-048 | Measured server work, allocations, packet sizes and fairness at specified section/module/order/buffer limits; no unbounded per-tick scans or queue growth. Profile report separates observation from target and includes load/unload spikes. |
| MM-055 | Run accumulated full-pack acceptance and publish readiness evidence | MM-049–054, MM-057 | Clean committed-source build/CI, GTNH 2.9.0 + GTNL client/dedicated run, physical power and survival crafting/NEI, actual SCADA flow, quests, restart and regression matrix; no user manual test request. Document supported/blocked maps and build provenance. Release only if gates pass. |

## External dependencies and dependency graph

Task IDs identify planned work, not issue numbers or existing implementations. A comma means all listed prerequisites; an inclusive range such as MM-049–054 means every task in that range. Numbering remains stable even where a later-added prerequisite appears after an earlier-numbered task in the file. Execute by dependencies, never by numerical order alone.

| External condition | Meaning and affected work |
|---|---|
| Existing milestone gates | The active v0.1 work and required D01 foundations remain the engineering queue. D02 documentation does not cancel that work. Starting this workstream requires those gates or separately authorized independent work, with one writer per implementation branch. |
| EXT-D01-CONTENT | D01 electronics, original recipes and the actual single-district mastery event used by the Fabrication construction path exist and are verified. Required by MM-008; do not replace them with a cheaper placeholder. |
| EXT-D01-EVENTS | Verified D01 endpoint/event/history interface accepts exact production and net-flow events without double counting. Required by MM-033. Local processing does not manufacture a fake event adapter to satisfy this condition. |
| EXT-D01-ACCESS | Verified D01 role/claim/network-path contract for remote access. Required by MM-034. Until supported, owner-only local mode remains explicit; unavailable remote permissions cannot default to allow. |
| EXT-D03-THERMAL | Product decisions and a concrete bounded thermal-prototype contract from D03. Required by MM-057; without them MM-055 cannot close the 0.3 gate. No guessed coefficients or neutral fixture can satisfy this dependency. |

These are external conditions, not hidden circular D02 task dependencies. In particular, MM-030 defines physical tradeoffs without requiring a working thermal model; MM-057 adds the D03-approved prototype afterward. The first two-module slice does not depend on MM-057, while completion of D02 does.

## Critical path and staging

1. **D02-A / first useful slice:** MM-001, MM-002 → MM-056 (persistence ADR) → MM-004–014, MM-016, MM-031 → MM-015. Respect every row's prerequisites; MM-056 must precede resource writes in MM-007/MM-012, and MM-008 has the D01 content dependency. MM-003 can proceed as independent read-only compatibility work. This produces one usable, tested HV line.
2. **D02-B / connected factory:** MM-017–026 → MM-032–034. Local routing and job handling use actual bounded queues and buffers; recycling cycles do not recursively generate orders.
3. **D02-C / physical engineering:** MM-027–030; after EXT-D03-THERMAL is resolved, MM-057. Safe sectional reconstruction and measured/approved thermal behavior are separate deliverables.
4. **D02-D / catalog:** MM-035–048, MM-058–060 in dependency order. MM-058/MM-059 precede MM-040; MM-060 precedes MM-047. Small content batches may use isolated branches only after their common adapters are proven; avoid parallel writers on the execution core.
5. **D02 acceptance:** MM-049–055. MM-055 also requires MM-057. Most fixtures already exist from their implementation task; this stage executes and reviews the accumulated matrix rather than postponing all verification until the end.

## Codex work prompt

> Продолжай текущую очередь из HANDOFF; D02 не прерывает активную MV-задачу. Когда выполнены необходимые gates v0.1 и D01, прочитай D02-modular-manufacturing.md, D02-module-catalog.md и этот backlog. Выбери одну доступную задачу с выполненными зависимостями, проверь текущий HEAD и работай в отдельной рабочей ветке с одним writer. Сначала добейся D02-A: реальный HV-комплекс, Bender и Wire Drawing, две физические линии, построенные буферы и порты, настоящее EU, локальный экран и корректное сохранение. MM-056 обязателен до записи ресурсов; MM-016 обязателен до объявления параллельности проверенной. Сохраняй оригинальные recipe maps и требования; не включай неподдержанный subtype через заглушку. Реализуй, запусти подходящие автоматические проверки и реальные игровые fixtures, проверь diff, закоммить и обнови HANDOFF с доказательствами. Не проси PO тестировать вручную. Не сливай PR и не выпускай релиз автоматически. Если dependency или тест недоступен, оставь точную причину и следующий проверяемый шаг; не отмечай работу завершённой.

## Completion and reporting rules

- Every task starts **PLANNED**. A task may become IN_PROGRESS only when its explicit and external prerequisites are satisfied. A dependency not yet available is reported as BLOCKED; documenting its absence is not completion.
- DONE requires the actual acceptance behavior, committed implementation, reproducible relevant verification and links/paths to evidence. Record supported recipe subtypes and untested cases explicitly. A draft specification, mock adapter, passing compile or green generic CI alone cannot establish game support.
- A result report names task ID, commit, changed paths, exact test commands/scenarios and results, environment/pack pins, unresolved limits and the next available task. Distinguish domain, dev-classpath, client/dedicated, normal restart, interrupted save and full-pack evidence.
- Completion of MM-015 means **D02-A complete**, not all of D02. Catalog completion means 32 distinct implemented process types in five valid families with defined recipe scopes; controller tiers and reused Nexus modules do not inflate that count.
- MM-057 cannot be completed from guessed D03 rules. A neutral thermal fixture may support early development but does not satisfy the roadmap's thermal prototype or MM-055.
- No issue is closed and no release is labeled playable while a required gate remains open. Preserve the active Codex queue, stable IDs, earlier save data, original GTNH progression and one physical module = one lane throughout.
