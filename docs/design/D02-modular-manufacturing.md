# GTIE Detailed Game Design D02 — Modular Manufacturing

**Document version:** 1.0, 14 December 2026 (Asia/Bangkok).  
**State:** implementation specification; product choices approved in D02, detailed rules proposed by design lead; no D02 game implementation is claimed.  
**Target:** GTNH 2.9.0 / Minecraft 1.7.10 / GTIE 0.3 workstream, following the existing 0.1 and D01 gates.

Companions: [module catalog and compatibility evidence](D02-module-catalog.md), [bounded implementation backlog](D02-backlog.md), [GDD 1.0](../GDD-1.0.md). D01 is a separate unmerged design contribution: [pinned D01 specification](https://github.com/Defou1ts/GT-Industrial-Evolution/blob/ca9b87620a992c80b0de1560d6ab15227b5b3424/docs/design/D01-industrial-districts.md), [PR #13](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/13).

Initial source baseline: codex/gtie-mv at **0c8375ccba10786f674ac1f5f5571b518bc0c392**, draft [PR #12](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/12). Before publication, the advancing branch and HANDOFF were rechecked at **0c14b407f10acce618eed003a27ebb6d4cb04469** (the first-sensor quest event); the documentation branch is based on that newer commit. Read current HANDOFF before engineering; these SHAs are evidence, not instructions to reset an advancing branch. This design does not change the active MV task, its deadline, AGENTS.md, automation schedules, IDs, existing recipes or save data.

## 1. Authority and decision traceability

The user's latest D02 decisions govern this workstream. This document supersedes only conflicting provisional modular-manufacturing details of GDD section 4. The old section-by-tier parallel multipliers are withdrawn. No other GDD branch is removed.

| D02 decision | Binding product consequence | Detailed implementation rule proposed here |
|---|---|---|
| Five specialized families | No unrestricted universal factory | Fabrication, Refinery, Ore Processing, Advanced Manufacturing, Megafactory Nexus |
| Expandable physical sections | Installed world blocks determine plant size | Straight section spine initially; four physical bays per section |
| Internal buffers and visual routes | Real finite local inventories, visible material transfers | Typed buffers, explicit directed routes, bounded transfers |
| Manual recipes and tasks with priorities | Both modes are available | Per-module mode and shared finite job queue |
| Whole-module and component upgrades | Section-by-section modernization | Drain, isolate, replace, validate, resume |
| Parallelism from actual modules | More concurrent operations require more equipment | One physical production module = one execution lane |
| Equal baseline efficiency plus specializations | Same process has the same base economics | Trade area, buffering, access and continuity; no passive recipe multiplier |
| Original GregTech recipe maps unchanged | Preserve original process and progression | Explicit map/host capability profiles; deny unsupported requirements |
| 20–40 production module types | A substantial specialized catalog | 32 distinct process types; tiers do not inflate the count |
| SCADA process diagram | In-game operational engineering interface | Plant, sections, routes, jobs, diagnostics and trends |

The rightmost column, exact catalog, dimensions, capacities, component BOMs and costs are **v1 design defaults**, not additional answers previously given by the user and not measured balance. Codex may resolve routine API details safely, but must record changes to these defaults. Changes to the binding product choices require a new product decision.

**Global invariants:** no original recipe replacement; no original machine nerfs; no bypass of voltage, environment, research or specialized-machine requirements; AE2 retains external autocrafting/storage; no forced chunks; no offline catch-up; no free resources or hidden parallel lanes. Commissioning remains exclusive to the seven wonders.

## 2. Player experience

The first playable loop is: craft a Fabrication core and section at HV, install two real modules, supply inputs and power, choose supported original recipes, observe independent operations, then add more modules to expand capacity.

Later the player connects stage buffers with visual routes, assigns a bounded batch job, observes which stage limits output, adds physical capacity to that stage, and modernizes one isolated section. Existing GT machines remain useful for early progression, specialized recipes and processes not certified for GTIE.

The operational value is fewer separately configured external connections, visible internal work and reservations, bounded batch control and sectional service. This is not an automatic promise of smaller area or lower EU per item. Compare equivalent original and GTIE lines during balancing: setup interactions, external ports, changeover time, blockage, material cost, area and energy. If the new plant costs more without a useful observed management/continuity benefit, revise the construction cost or interface instead of inventing a passive recipe bonus.

A plant may operate locally without an Industrial Control Center. District membership adds authorized remote management and history according to D01. Loss of the district network freezes new remote commands; it does not erase a local queue or turn valid local equipment off. Multi-district coordination still requires the formed HV Center specified by D01.

No full digital planner, IPU cluster, robot, external AI or AE2 connection is required to run the first HV factory.

## 3. The five families

Family minimum tiers are planning defaults; the effective unlock is the later of the family tier, actual component availability and the original process's requirements.

| Family / stable key | Earliest intended tier | Physical purpose | Allowed section/process profiles |
|---|---|---|---|
| Modular Fabrication Plant / fabrication | HV | Mechanical conversion and basic thermal/material preparation | F01–F11 |
| Industrial Refinery / refinery | EV | Fluid chemistry and reagent preparation | R01–R11 |
| Ore Processing Facility / ore | EV | Mineral and raw-material separation | O01–O06 |
| Advanced Manufacturing Complex / advanced | IV | Components, circuits and precision assembly | A01–A04 |
| Megafactory Nexus / nexus | ZPM | Large coordinated mechanical-to-component manufacturing lines | Separately qualified Fabrication and Advanced sections only |

Nexus is a physical production complex, not just an OS scheduler. Its mechanical and assembly sections contain the same actual qualified modules as the smaller families. Each section retains its own recipe profile, power rating, tooling and environmental requirements. It does not gain Refinery, Ore, magic, biology, particle, research or arbitrary add-on maps. Those enterprises continue supplying it externally.

The Nexus benefit is a larger connected production layout, explicit intermediate buffers and coordinated queues. It supplies no perfect overclock, extra product, free transfer across dimensions or second lane per module. Reusing a module in Nexus does not create a 33rd catalog type. Unlocks for both contributing families are prerequisites; a ZPM shell alone is insufficient.

## 4. Physical structure and ownership

### 4.1 Proposed v1 construction grammar

All five families use a common section protocol; their casing and allowed modules differ. The initial implementation uses a straight horizontal spine with rotations, avoiding a free-form validator before the production engine is sound.

Coordinates below are a deterministic construction proposal, not a rendered block diagram. X is width, Y height, Z extends from the front.

| Part | Coordinates / dimensions | Required function |
|---|---|---|
| Front core | X 0–4, Y 0–4, Z 0–2 | Family controller, service access, power interface, data interface |
| Core functional replacements | Controller (2,1,0); power (0,1,1); data (4,1,1) | Unique positions; controller supplies local service access |
| Section k, zero-based | X 0–4, Y 0–4, Z = 3+4k through 6+4k | Structural ring, internal channel, four physical bays |
| Four bays in section k | (1,1,4+4k), (3,1,4+4k), (1,1,5+4k), (3,1,5+4k) | One module or compatible utility block each |
| Mandatory section buffer ports | Input assembly (0,2,4+4k); output assembly (4,2,5+4k) | Accessible side-face replacements outside the production bays |
| Main internal channel | (2,0,z), z = 1 through 2+4S | Continuous rated channel replaces the central floor casing |
| Rear cap | X 0–4, Y 0–4, Z = 3+4S | Closed valid rear boundary |
| Total envelope | 5 × 5 × (4+4S), S ≥ 1 | One section starts at 5 × 5 × 8 |

The side/floor/roof perimeter is formed casing, with a small explicit allowlist of functional replacements. Z=0 and the rear cap are full closing planes except the specified functional replacements; the other layers have a perimeter where X=0/4 or Y=0/4. Interior cells are air except installed bays and certified isolation parts. Interior air is not charged as casing. A compiler-generated shape catalog must specify every allowed hatch/window/service replacement before survival recipes are enabled; it must show exact counts in the builder UI. Do not accept every block in a generic casing ore dictionary.

The generated shape catalog must assign unique physical coordinates to each mandatory input/output buffer assembly, its accessible ports, power/data replacements and every isolation boundary. These parts cannot share production bay coordinates or exist only as an unbuilt controller inventory. D02-A cannot pass its structure/survival gate until this coordinate and BOM mapping is complete.

The central interior corridor remains available for service. A functional bay contains one actual installed block, never an invisible inventory card that represents dozens of machines. Empty bays are visibly blank. Optional utility blocks consume a bay. More elaborate physical variants may follow the same validated interface without changing recipe economics.

Initial extension attaches at the rear only. Section IDs do not depend on array indexes; later reconstruction must not transfer one section's inventory or operation to a neighbor by renumbering.

### 4.2 Capacity defaults

These are engineering/packet limits, not free processing multipliers.

| Certified structure tier | Maximum sections | Physical bays | Maximum installed production lanes if every bay is productive |
|---|---:|---:|---:|
| HV | 4 | 16 | 16 |
| EV | 8 | 32 | 32 |
| IV | 12 | 48 | 48 |
| LuV | 16 | 64 | 64 |
| ZPM and higher, initial implementation | 32 | 128 | 128 |

A family cannot run below its own unlock tier. A higher controller tier does not upgrade installed process heads or electrical interfaces. These limits are expandable only after profiling and a documented balance revision.

One physical controller owns a plant UUID. Section, module and buffer IDs are stable subordinate identities. A module position belongs to exactly one plant. Structure overlap, duplicated identity, two cores claiming the same section, foreign ownership and unsupported schema result in an explicit blocked state. A blueprint or dropped empty module contains a type/configuration template, not a copied active world identity.

### 4.3 Loaded sections and local isolation

The first vertical slice may require the complete plant to be loaded. The completed D02 sectional contract allows a loaded core and a **contiguous, validated prefix** of sections to operate. An unloaded or isolated section cuts the material spine; later sections are not treated as connected through the gap. No implicit chunk loading.

A loaded prefix may operate only when an installed, loaded and certified isolation/end boundary closes it immediately before the disconnected region. Without that boundary, loss of a required downstream section pauses the whole affected structure. An unloaded block cannot serve as the closing boundary.

An optional certified section-isolation/service boundary can therefore preserve a healthy upstream prefix during rear extension or rear-section work. Removing a shared power interface, core or mandatory common wall stops all affected sections. Independent sections continue only when their real structure, closing boundary, power and routes remain valid.

D02 never simulates production in unloaded sections, elapsed real time or server downtime. After reload, validate identities, geometry, ownership and resources before accepting new operations.

## 5. Production modules and physical parallelism

A module consists of a process head plus compatible control, power and mechanical/tool components. These are real owned items in defined slots or construction parts. It has one certified recipe profile and one current operation.

For process r:

- Installed lanes = number of installed, qualified physical modules supporting r.
- Running lanes ≤ installed lanes.
- Running lanes may be fewer because of input, power, environment, output, pause or scheduler budget.
- CPU upgrades, IPU, controller tier, an order quantity and a larger casing never create additional lanes.
- Minimum execution time is one paid server tick per operation per module.
- A batch of 64 is a queue of individual operations. It is not a 64× parallel multiplier.

Different recipes may run on different modules concurrently. One module cannot simultaneously execute two recipes. Each lane has independent input reservations, reusable tooling and output accounting.

**Example:** three Wire Drawing modules and one Bending module permit at most three concurrent wire operations and one bending operation. Replacing a processor changes no lane count. Removing a wire module after draining it reduces wire capacity to two.

The pinned GT ParallelHelper can increase parallelism for sub-tick overclock and batch mode. Merely setting maxParallel to one is insufficient. Disable or bypass those paths and prove the lane invariant against the actual helper behavior. See the evidence in the catalog.

## 6. Original recipe semantics

### 6.1 Explicit compatibility profile

A ModuleRecipeProfile contains an exact executable map identity, a certified original reference host, supported recipe subtypes, required inputs/outputs/tools, voltage/amp and overclock behavior, environmental/metadata guards, lookup/preview rules and evidence version.

Using a RecipeMap is not enough: the original host may enforce requirements outside the map. Unknown or unsupported requirements fail before consuming ingredients. No fallback to a cheaper recipe, different map, wildcard process or fabricated output.

Preserve as applicable:

- Exact item/fluid inputs, output quantities, alternatives, NBT and container handling.
- Probabilistic item inputs, item outputs, fluid inputs and fluid outputs.
- Non-consumed circuit selectors, molds, lenses and other tooling.
- Recipe duration and power calculation, map amperage and verified host behavior.
- Cleanroom validity/cleanness, gravity, heat, compression tier and any recipe/host-specific metadata.
- Real research prerequisites for any future certified process that has them.
- Enabled/fake status and dynamic backend behavior.

The 32 types are a catalog commitment, not a claim that every recipe in each map can already run. Catalog status must distinguish **planned**, **source mapped**, **adapter implemented**, **dev verified**, and **pack verified**. Unsupported subtypes stay visible with a precise reason; do not claim full-map support.

### 6.2 Equal base efficiency

At the same permitted voltage and conditions, a module follows its certified original process economics. D02 adds no recipe-level speed, EU, yield or perfect-overclock bonus. Controller/service energy is a separately displayed infrastructure cost.

Overclock uses the certified host's rules, limited by the real module and power interface. The D02 operating profile stops advancement at the last supported one-tick operation and calculates power for that selected operating point. Unused voltage headroom grants neither extra operations nor an additional EU charge. Native sub-tick/batch throughput multiplication is outside D02 certification because it conflicts with one physical module = one lane. Reference-host parity compares the same selected supported operating point; do not claim parity with a forbidden native throughput mode.

Ordinary power shortage pauses paid progress safely; it does not cancel the consumed inputs and start a new recipe. Multiple low-voltage packets must not be summed into a fictitious higher recipe voltage.

GTIE may add crafting recipes for its own cores, frames, components and modules. Those are new GTIE entries, not edits of original recipes. Production modules never substitute a GTIE-discounted variant of an original process.

### 6.3 Stateful recipes and previews

SCADA previews never invoke a side-effecting backend on a live mutable inventory. Use immutable copies and a certified preview adapter. Dynamic outcomes may display as unknown until a valid operation is committed.

Recipe identity must include a semantic fingerprint: map/profile version, concrete input matching, outputs/probabilities, metadata, duration and power rules. Do not persist a Java object index as the identity. After an upgrade or pack change, unmatched semantics block the saved operation for diagnosis instead of rerolling or silently changing it.

Random results and chance-consumption decisions are committed once per operation and persist with it. Reload, output blockage, UI hover, route edit or job retry must not reroll them. Original documented probabilistic losses, including applicable cleanroom behavior, remain part of the process; overflow or delivery failure must never introduce additional silent voiding.

## 7. Real buffers and routes

### 7.1 Buffer model

A section has finite installed input and output buffer assemblies. A default small assembly provides **16 normal item slots and four separately typed 8,000 mB tanks**; this is a provisional construction cost/capacity, not free player storage. Items obey their real stack limits and NBT identity. Different fluids do not merge. Empty tanks may be assigned; occupied tanks cannot change type.

Each section initially installs one input and one output assembly in its bill of materials. These are distinct from the four production bays. A utility buffer in a bay adds one additional assembly and removes one potential production lane.

Buffers expose physical ports. Each record tracks actual contents, operation reservations, job ownership, revision and port ACL. Input already in escrow is not available to another module. Reusable tools are allocated to a specific lane for the operation; one physical tool cannot serve four simultaneous reservations.

All possible outputs must have a valid bounded reservation before input commitment, including by-products, returning containers and distinct fluids. A recipe needing more distinct outputs than the installed assembly can hold is blocked until actual capacity is added.

### 7.2 Route contract

A route connects an explicit source buffer port to an explicit destination buffer port within the same validated plant spine. It stores stable IDs, item/fluid type, filter, priority, transfer cap, destination reserve/minimum stock, enabled flag and revision.

The route engine transfers real contents; a recipe does not see the inventories of the whole plant as one combined bag. A direct route may cross several adjacent loaded sections but requires an intact internal channel path and uses its shared capacity. No crossing a disconnected section, dimension or another plant via a data cable.

Initial configurable limits:

| Resource | Default |
|---|---:|
| Routes per plant | 128 |
| Route priority | 0–9 |
| Transfer quantum | 64 items **or** 1,000 mB |
| Shared section-boundary capacity | 1 quantum per server tick per direction |
| Route attempts per plant per tick | 8 |
| Route attempts globally per tick | 128 |

Every boundary crossed is checked and debited; a long edge is not an unlimited teleport. Item and fluid accounting remain separate. Shared boundary throughput is an engineering transport limit, not a change to a recipe. The first simple adapter may use one-hop edges and later add certified multi-hop paths.

Outputs generated or transferred in tick t become available for a further route hop no earlier than tick t+1. This prevents instantaneous cyclic processing.

Cycles are allowed for real recycling, catalyst return and by-products. They use finite buffers, normal transfer costs and per-tick budgets. The editor warns about closed cycles with no sink and blocked reserves. It must not recursively execute an entire cycle or invent initial contents. A deadlock pauses with the implicated buffers/routes shown; it never clears inventories to resolve itself.

Routing priority only chooses transfers. It does not increase a job's manufacturing priority.

### 7.3 Editing live routes

A client edits a draft graph. Validate roles, version, port types, loaded path and limits on the server, then atomically activate a new graph revision. Running operations retain their existing reservations; route edits cannot steal reserved capacity. A full destination or a removed optional route causes backpressure, not output loss.

Job ownership applies to reserved quantities/lots, not implicitly to every item in a shared buffer. A transfer preserves the lot's parent job ID. A stage of the same parent job may consume its designated intermediate lots; an unrelated job or export cannot. Reserved quantities are unavailable without a deliberate authorized reassignment. Canceling a future route cannot retroactively change the recipient of a committed output.

## 8. Manual operation and production jobs

Each module is in exactly one of two production modes:

- **Fixed recipe:** the player selects a supported recipe plus one-shot or repeat-while-supplied behavior. Inputs, output space and conditions still control admission.
- **Job queue:** the module chooses an eligible operation from the plant queue.

The plant can mix both modes across modules. Mode changes apply to the next operation, never restart the current one for free. Neither mode overrides an emergency stop, local interlock or missing requirement.

A local job contains a UUID, creator, optional external request key, priority 0–9, creation sequence, requested recipe or player-approved route template, operation/attempt limit, input budget, output destination and completion rule. Maximum 128 outstanding jobs per plant is the initial default.

The first job model requests **N operations**. A target of N items is exact only for a deterministic certified process; chance-based output instead requires an explicit maximum attempt/input budget and shows an estimate. A bounded target-stock job may stop at its goal or budget, whichever arrives first, and reports shortfall. It never retries indefinitely.

Manual production is represented in the same reservation scheduler with visible priority, default 5. Queue scheduling is deterministic: higher effective priority first, then oldest eligible sequence, then stable module ID. Default aging promotes a waiting eligible job by one priority step per 1,200 loaded ticks, capped at 9. Strict priority is an explicit configurable policy and warns that starvation is possible. Power allocation preserves fair progress among already started operations; an admission priority is not permission to strand consumed inputs indefinitely.

A line template assigns supported recipes to named stages and buffers. The player supplies the valid intermediate quantities/routes. The template expands once into a bounded explicit list of stage jobs with recipe, operation count, module eligibility and input/output bindings. The expanded stages count against the queue limit. Material-route cycles never recursively create jobs or additional attempts. D02 does not recursively discover arbitrary recipe trees or replace AE2's external autocrafting planner.

Canceling a queued job releases only untouched reservations. Canceling an active job stops admission of further operations; current committed operations drain to their reserved outputs. A power-starved operation remains paused until it can be safely completed or explicitly quarantined for recovery. Do not refund consumed ingredients while retaining progress or produced output.

A job is finished only when its completion condition is met and the result exists in the designated buffer. UI submission, input reservation and recipe progress are not completion evidence.

## 9. Operation state and conservation

Conceptual operation states:

~~~mermaid
stateDiagram-v2
    [*] --> Waiting
    Waiting --> Reserved: inputs and all outputs fit
    Reserved --> Running: commit one operation
    Reserved --> Waiting: release untouched reservation
    Running --> Paused: missing power or valid structure
    Paused --> Running: revalidated
    Running --> Completed: paid progress reaches duration
    Completed --> Delivered: one accounted transfer
    Running --> Quarantined: ambiguous persisted state
    Paused --> Quarantined: recipe or identity mismatch
    Delivered --> [*]
~~~

The code may combine transaction-internal steps, but it must preserve these distinctions.

An OperationRecord includes operation ID, plant/section/module IDs, job ID, recipe/profile fingerprint, escrowed consumed inputs, reusable tooling locks, output reservations, committed probabilistic decisions/results, paid progress, measured recipe EU, phase and revision.

All mutations occur on the server thread. Admission checks and reservations are atomic against the current owned buffer state. In Completed, outputs exist only in the operation's result escrow and are unavailable to routes, players and other jobs. Delivered atomically moves that escrow into the already reserved destination buffer and clears the escrow in the same authoritative plant state. An implementation may combine completion and delivery into one atomic mutation; it must never expose both copies. A delivered operation cannot be delivered again after a reload.

Content accounting must distinguish external receipt, available contents, reservations, consumed recipe inputs, resulting outputs and authorized export. Since recipes transform materials, test conservation against the certified recipe ledger, not by requiring identical item counts before and after conversion.

### Durability boundary

One authoritative versioned PlantRuntimeStore owns GTIE buffers, operations and job reservations. Initial target is a separate manufacturing WorldSavedData payload; physical port tiles expose validated views and do not persist a second live copy of the same contents. D01's network registry stores references/identities, not duplicate item amounts.

Before implementing this choice, a persistence ADR must verify write behavior, size limits, ownership and coupling with actual GT energy storage. If another arrangement is safer, record why and preserve the single-owner resource contract. A generic journal is not proof of crash atomicity across independently saved files.

Required guarantees are separated:

1. Deterministic internal GTIE transactions and coherent save/reload.
2. Tested recovery at internal reserve/start/finish/deliver boundaries.
3. Explicitly bounded, adapter-specific handling of external inventories, player inventories, GT EU and different chunk saves.

Ordinary IInventory/Forge fluid interfaces do not automatically provide durable transaction IDs. Never promise general exactly-once transfers across them merely because GTIE keeps a journal. Use capability-specific reconciliation. Ambiguous transfers or energy/progress state enter QUARANTINED; retain evidence, block automatic replay/refund and report what is unresolved. Do not guess the more profitable state.

Full-pack release evidence must list normal-restart, interrupted-save and external-transfer coverage separately. A supported local transfer must have its actual guarantees documented. AE2 integration belongs to D04 and must not be replaced with simulated stock in D02.

Malformed/future schemas retain original data and block writes. Size limits apply before allocating collections. Enforce the runtime size budget before accepting external contents, committing an operation or expanding queues. Reject attempted growth without moving resources if it cannot fit; never truncate live contents. The persistence ADR defines bounded retention/compaction for delivered records and idempotency evidence; active and unresolved records cannot be discarded. Old worlds without manufacturing data create no plant automatically. Never alter D01 or v0.1 data as a side effect of installing D02.

## 10. Power, heat and service boundaries

Actual GT power adapters pay each operation's certified EU/t and the plant's disclosed overhead. No progress accrues for an unpaid tick. Packet voltage, amperage, module rating and overclock are independently checked; the adapter is verified against the pinned API.

Proposed overhead: **16 EU/t per enabled core + 4 EU/t per operating section**. The interface displays recipe EU/t and overhead separately. Disabled/offline structures do not incur phantom paid work. This is a balancing default; compare against equivalent separate machines before retaining it.

Power starvation pauses rather than rerolls. A larger stored-EU value is not proof of sufficient voltage or accepted amperage. The thermal centrifuge map's amperage is a specific compatibility case, not a reason to assume every process uses one amp.

D02 exposes heat, wear and service interfaces for **GTIE equipment only**. This document does not settle the unanswered thermal coefficients, coolant chain, aging model or new user-facing maintenance burden. Those are the next D03 decisions. Initial development fixtures may use a clearly labeled neutral thermal profile to verify recipe conservation; that is not the complete 0.3 thermal feature and must not be reported as such.

The 0.3 gate still requires the approved bounded thermal prototype described by the roadmap. Implement it after D03 defines the parameters. Until then, no heat-recovery energy, coolant bonuses or invented efficiency multipliers. Mandatory commissioning is not added to ordinary factories.

## 11. Engineering specializations

Specialization is the consequence of installed components and layout. The SCADA reports it; a dropdown does not grant a bonus.

| Physical choice | Benefit | Cost/tradeoff |
|---|---|---|
| Every bay contains a production module | More installed lanes per section | Less local buffer/service room |
| A bay contains an additional buffer assembly | More reserve space, less starvation/blocking | One fewer production lane and additional materials |
| Certified section isolation boundary | Adjacent independent sections can remain operational during suitable work | More service parts/space; dependent routes still pause |
| More modules at lower permitted voltage | More concurrent operations without extra overclock | More equipment, floor area and wiring |
| Higher permitted module voltage | Certified original overclock on the same lane | Real higher-tier components/power and original energy tradeoff |
| Additional cooling/service provision | Future D03 operating continuity within real limits | Actual space, parts and operating cost; no D02 recipe discount |

At equal supported operating conditions, moving a machine into a compact or spacious shell changes no recipe inputs, outputs or base rate. More buffer capacity may improve measured utilization, which is distinct from making an individual recipe cheaper.

## 12. Upgrades and reconstruction

### 12.1 Upgrade axes

- **Whole module:** exchange an empty drained module for another qualified physical module.
- **Control processor/mainboard:** support a higher verified hardware rating or queue/interface features, never extra lanes.
- **Actuator/tool/process head:** qualify mechanical capability and actual recipe prerequisites.
- **Power interface:** accept the verified electrical rating; no implicit voltage from controller labels.
- **Buffer/service assembly:** change physical capacity or isolation capability.

A module's effective recipe tier is limited by the lowest required certified component and real power capability. Replacing only its processor cannot turn an HV process head into a ZPM machine. A new process type requires that actual process head; a GUI selection cannot turn a Bender into a Chemical Reactor.

Every upgraded component has a crafting recipe and real inventory movement. No zero-cost checkbox upgrade.

### 12.2 Section maintenance protocol

1. An authorized player requests drain on a section or module.
2. Stop new admissions; show current operations, reservations and upstream/downstream impact.
3. Finish current work or leave it safely paused; do not force-complete.
4. Isolate routes after owned outputs/resources are accounted for.
5. Unlock replacement only when the target is empty and no longer owns an active operation. Other sections may run if their prerequisites remain intact.
6. Consume the actual replacement, return the removed empty component once, validate identity, capacity and power.
7. Reconnect approved routes and resume explicitly.

A smaller buffer cannot replace a full larger buffer. A module item cannot contain copied running resources. Existing job/module bindings use stable IDs; when a type changes, incompatible bindings become blocked pending editing.

Normal removal of a nonempty active controller/section is rejected with a drain explanation. Unexpected world destruction preserves an orphan/quarantined runtime record instead of copying its contents into both world drops and recovery storage. Owner-only recovery requires validated removal of the old physical identity, a real replacement structure, one active authority and a recovery log. This behavior requires destructive-event and restart tests before claiming resource preservation.

## 13. SCADA interface and actionable diagnostics

The factory controller opens a local in-game SCADA; authorized district terminals may open the same domain view when their feature tier supports it. D02 adds a factory view, not a mandatory web app.

| View | Player-visible content |
|---|---|
| Overview | Family, tier, formed/loaded state, installed/running/blocked lanes, throughput, actual recipe EU and overhead |
| Sections | Ordered physical sections, bays, power/route connections, local work and isolation state |
| Flow | Buffer nodes, module stages, directed item/fluid edges, rates, fill/reservations, blocked paths |
| Module | Original recipe/profile, actual requirements, tooling, permitted OC, current operation |
| Jobs | Quantity/attempt limit, budgets, priority, progress, output destination, stop/drain/cancel |
| Diagnostics | Reason, affected object, evidence and concrete next action |
| Trends | D01 history, operation completion events, utilization, coverage and bottleneck evidence |
| Service | Drain, impact preview, authorized replacement and recovery |

Use shape/icons/text as well as color. Display missing data and stale/offline states rather than zeros. "Install one more Wire Drawing module" is meaningful only when observed evidence supports a throughput bottleneck; a full output buffer instead points to downstream delivery.

Initial diagnostics include NO_INPUT, NO_OUTPUT_SPACE, NO_POWER, VOLTAGE_TOO_LOW, WRONG_TOOL, WRONG_ENVIRONMENT, UNSUPPORTED_REQUIREMENT, ROUTE_BLOCKED, SECTION_OFFLINE, SECTION_ISOLATED, STRUCTURE_INVALID, OWNER_MISMATCH, RECIPE_CHANGED, SCHEDULER_BACKLOG and RECOVERY_REQUIRED. Each has EN/RU/DE text and a recoverable next action.

The visual route editor supports pan/zoom, selection, draft changes, typed port connections, validation and explicit apply. It does not promise the full Architect 3D editor or scientific digital twin. Static demand/queue estimates are labeled estimates; measured production comes from committed completion events.

## 14. Domain and server interfaces

Suggested names below are internal design concepts, not claimed existing API classes.

| Record/service | Responsibility |
|---|---|
| PlantDefinition / PlantState | Family, controller identity, owner/civilization, tier, revision and state |
| SectionState | Stable ID, footprint, capabilities, bay bindings, isolation and loaded validation |
| ModuleState | Type/profile, physical position, installed components, mode and one operation |
| BufferState | Typed contents, capacity, reservations, access and revision |
| RouteGraph | Explicit edges, physical channel path, budgets and graph revision |
| JobQueue | Bounded jobs, priority/aging, input budget and completion semantics |
| OperationRecord | One committed recipe attempt and its durable accounting |
| RecipeCompatibilityAdapter | Pinned lookup, original semantics, requirements and safe preview |
| PowerPort / PermissionPort / LoadedWorldPort | Verified GT payment, D01 rights/claims and no-load lookup |
| PlantRuntimeStore | Versioned single-authority contents and recovery |
| PlantViewSnapshot | Immutable paginated UI/telemetry view |

Simulation and test fixtures depend on domain interfaces, not client classes. Optional integrations must not load missing mod/client classes on dedicated servers. No live world mutations from async workers.

A plant is one managed host endpoint in D01 with bounded subordinate section/module views, not dozens of hidden independent networks. The plant view still enforces its own size and scheduler quotas. Physical module counts are separately visible in statistics.

Only exact GTIE completion events count as production. Internal transfers are NET_FLOW and do not count as another manufactured output. Multiple district displays or faces must not duplicate totals.

## 15. Scheduling, packets, access and limits

Initial defaults, subject to measured tuning:

| Work/size | Limit |
|---|---:|
| Completed live module steps per plant per server tick | 128 |
| Global module progress/admission work slots per tick | 256 |
| New admissions per plant / global per tick | 4 / 64 |
| Structure validation cells per plant / global per tick | 256 / 2,048 |
| Active routes/jobs per plant | 128 / 128 |
| UI table page | 16 rows |
| Trend query | 120 points |
| Request payload | 16 KiB maximum |
| Configuration mutation rate | 1 per 4 ticks per player, with coalescing |
| Runtime decode cap | 1 MiB per plant initially; refuse excess safely |

Admission uses both its own budget and the shared work budget. Fair round-robin prevents one large plant from monopolizing the server. If budgets prevent service, show backlog and advance only work actually performed and paid. Do not calculate imaginary elapsed-tick production.

Do not scan every recipe map every tick. Cache only when the certified backend allows it; invalidate on input/profile/registry changes. Maintain bounded dirty geometry and route queues. Profile realistic clients and dedicated servers before changing limits; none of these defaults is a measured TPS guarantee.

D01 roles apply: viewer reads, operator submits/pauses permitted jobs, engineer changes topology/components/configuration, owner administers access/recovery. Until the role adapter is verified, owner-only is the supported mode. Every read and write validates current permission, claim protection, container/range, identity, loaded state, revision, type and payload.

A client cannot supply arbitrary recipe NBT, executed code, world coordinates outside permitted scope or manufactured outputs. IDs in a packet are references for server lookup, not proof of ownership. Local interaction uses the existing eight-block range convention; remote terminal access requires a validated authorized network path.

## 16. Deliverable stages and release meaning

| Stage | Observable result | Explicitly incomplete afterward |
|---|---|---|
| D02-A, first vertical slice | One HV Fabrication plant, one section, Bender + Wire Drawing, finite buffers, actual EU, manual recipes, honest status and restart | Remaining catalog, advanced routes/jobs, sectional upgrades |
| D02-B, production line | Physical-lane scaling, route editor, finite batch queue, priorities and backpressure | Specialized families and all backend adapters |
| D02-C, engineering | Safe section modernization, utility tradeoffs, district history, approved D03 thermal prototype | Remaining process qualification |
| D02-D, catalog and integration | All five families and 32 module types implemented with explicit supported recipe scopes | Nothing may be claimed pack-verified before actual tests |
| D02 release gate | Automated dev + actual full-pack client/server evidence, persistence, permissions, balance and progression | Any untested capability remains labeled experimental |

D02-A is the first useful implementation target. It is not a completed 32-module release. Do not postpone this slice until every future material, robot or megastructure exists. Conversely, do not close D02 because two modules compile.

The backlog contains the ordered work and proof obligations. No manual testing is assigned to the product owner. Codex must automate reproducible fixtures and collect actual evidence. Where automation or full-pack access is unavailable, report an exact blocker and keep the gate open rather than claim success.

## 17. Acceptance matrix

| ID | Required behavior | Minimum evidence |
|---|---|---|
| AC01 | Physical module count bounds concurrent operations | 1/2/4-module test, CPU and sub-tick/batch regression |
| AC02 | Certified original recipe semantics retained | Comparison to original host, all inputs/outputs/chances/NBT/tool cases |
| AC03 | Real progression gates retained | Wrong voltage/environment/metadata negative cases before consumption |
| AC04 | Actual paid progress only | GT EU injection/debit trace, deficit and recovery, no amp-to-voltage shortcut |
| AC05 | Finite output handling | Full item/fluid/by-product capacity, paused results, no silent overflow void |
| AC06 | Real bounded routes, including cycles | Backpressure, cycle/deadlock, disconnected path and fairness fixtures |
| AC07 | Manual/queued control and correct ownership | Priority, aging, cancellation, chance budget and destination assertions |
| AC08 | Coherent save and recoverable uncertainty | Restart plus reserve/start/finish/deliver interrupted-phase matrix |
| AC09 | Safe sectional modernization | Healthy independent section runs; altered section does not duplicate/lose contents |
| AC10 | No forced or unloaded production | Real chunk unload/reload, core loss, no catch-up, identity conflicts |
| AC11 | Server-authoritative permissions/UI | Two clients, claims, stale revision, malformed/replayed packet rejection |
| AC12 | Complete real catalog and survival sourcing | 32 process types, five families, stable registries, NEI, localized recipes |
| AC13 | Accurate instrumentation and practical performance | No duplicate production totals, bounded budgets, measured server/client traces |
| AC14 | Existing-world compatibility | Original GT recipes/IDs stable, v0.1/D01 migration, GTNL coexistence |
| AC15 | Honest delivery | Exact commit/CI/artifacts, scope and unrun cases in HANDOFF; no simulated test success |

## 18. Open decisions that must stay visible

The user has approved the product direction. Remaining technical/balance work is concrete, not a request to restart broad brainstorming:

- Exact registry IDs and original machine item references: allocate/check against the target pack.
- Structure replacement grammar and final casing quantities: generate and test the shape catalog.
- Component prices, section caps, buffer and channel capacity, overhead: proposed defaults, tune with equivalent original machines.
- Special recipe and cleanroom adapters: actual upstream and runtime validation, no placeholder compliance.
- Persistence/EU/external-inventory boundary: ADR and fault-injection evidence.
- D03 thermal/service coefficients and mandatory infrastructure: next design round.
- D04 AE2 protocol: later work; local D02 jobs do not imply a working ME adapter.

No empty implementation placeholder may masquerade as a validated requirement. Unsupported behavior is a visible state with a backlog task.

