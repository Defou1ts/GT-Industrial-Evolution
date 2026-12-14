# D03 — Thermal Engineering & Maintenance 1.0

14 December 2026 · Design for Codex · GTNH 2.9.0 · Planned
[Backlog](D03-backlog.md) · [D02 specification](https://github.com/Defou1ts/GT-Industrial-Evolution/blob/0b1c163b187e1e7ee42c6af219d277f70ff50679/docs/design/D02-modular-manufacturing.md) · [MM-057 and dependencies](https://github.com/Defou1ts/GT-Industrial-Evolution/blob/0b1c163b187e1e7ee42c6af219d277f70ff50679/docs/design/D02-backlog.md) · [GDD](../GDD-1.0.md)

## Product decisions

1A. First HV plant uses air. Expanded high-load plants need liquid cooling.
2C. Isolated secondary section loops exchange heat with a shared primary main through exchangers.
3C. Progress from heat capacity and temperature to flow, pressure, pipes and eventually boiling, condensation and freezing.
4B. Six to ten specialized coolants including GTIE formulations.
5a A then 5b B. Reuse heat first for GTIE reagent preheating, then steam with losses. Storage and climate uses have no assigned delivery order.
6B. Wear is tracked for major assemblies separately.
7B. First substantial service after 20–40 active hours at normal load.
8A. Manual replacement at HV, stationary parts depot at EV, robots from IV as robotics becomes available.
9C. Stop the affected module for local faults. Shared faults affect their actual dependents.
10A. Eight to twelve equipment types across the branch.

Everything below is a design default for implementation and tuning. Numerical values are game parameters, not physical specifications or additional PO votes. Scope is GTIE equipment only. Preserve original recipes, GT power authority, one D02 lane per physical module, AE2 logistics, wonder exemptions and the existing MV queue.

## 0.3 contract for MM-057

Deliver measured server-side heat from paid operations, a real installed air cooler, two isolated water branches on one shared main, pumps and heat rejection, local and shared stops, persisted heat/fluid state, diagnostics, and a basic major-assembly wear counter with manual service. First HV factory needs no water, digital server, robot or preheater. EV service, advanced coolants, phase changes and useful recovery are later increments. No commissioning sequence. A neutral heat fixture cannot pass MM-057.

### Reproducible balance fixture

Use fixed-point arithmetic with saved fractional remainders. HU is a game heat unit. Each module stores excess heat H ≥ 0 relative to the 20 °C reference. Candidate capacity C = 200 HU/K per module, T = 20 + H/C. Each paid lane tick adds 0.1 HU per recipe EU actually debited. Do not count controller overhead, stalled ticks or requested power. At most 10 HU leave each module per tick through the installed passive air fins, with 24 HU/t total per section, allocated fairly. Clamp all transfers to available heat and prevent cooling below ambient. Other heat paths draw only from the remaining balance.

Candidate warning 75 °C, trip 90 °C, reset eligibility ≤60 °C. Use unrounded temperature for decisions. Each tick validate structure and interlocks, pay for eligible work through D02, add heat, apply bounded physical transfers and check trips before the next paid step. Do not undo a paid operation or repeat its output. At trip, hold work, keep validated cooling available and show the cause. Resume by authorized acknowledgement only after all causes clear and the reset threshold is met. This reset policy is provisional. No restart overrides a local stop.

Synthetic oracle at 20 TPS with saturation and no other sinks:
- Two lanes at 80 EU/t each generate 8 HU/t each. Air handles both continuously.
- Four lanes at 80 EU/t each generate 32 HU/t. Equal air share removes 6 each. Each gains 2 HU/t and trips after 7,000 paid ticks from ambient. Warning starts at tick 5,500.
- With one tripped hot lane alone at 90 °C and passive air removing 10 HU/t, eligibility returns after 600 loaded cooling ticks. An active trip still requires acknowledgement.
- A liquid loop removing at least the residual 8 HU/t in the four-lane example at equilibrium prevents further accumulation. Test startup from ambient and real transient temperatures separately. These fixture loads do not claim a particular GT recipe.

### Liquid model

A primary circuit connects a pump, heat rejection and exchanger primary ports. Each secondary circuit connects its own pump, one section and an exchanger secondary port. Each closed loop requires a real finite fill. Heat crosses the exchanger, fluids do not. Use explicit loop and branch IDs, separate inventories and energy accounts. For the prototype support only validated closed, series paths per branch with a common primary ring. Reject unsupported topology with a reason. Never infer flow from the existence of a tank.

Prototype water defaults per circuit: 4,000 mB fill, 1 HU/(mB K), pump 16 EU/t, maximum flow 20 mB/t, head 100 game pressure units. Path resistance R = 1 per pipe segment + 4 per exchanger side + 4 per consumer or radiator. Flow = min(20, floor(100/R), minimum pipe rating) mB/t with paid pump and complete fill, otherwise zero. This is a simplified game curve. Keep mass in the closed circuit, never consume the full flow as makeup water. Do not sum two pumps in v1. Read validated paths from a bounded cache invalidated on edits/unload.

Each body has temperature from stored energy and capacity. Transfer hot to cold only. For a module-to-water or exchanger edge, cap transfer by 32 HU/t, flow × specific heat × temperature difference, available heat, and ΔT/(1/C_hot + 1/C_cold). Use the smaller side flow for water-to-water exchange. For radiator rejection to ambient cap by 64 HU/t, flow × specific heat × excess temperature and stored heat. Process edges in rotating deterministic order using updated balances. No duplicated debit for parallel consumers. Ambient losses are recorded. A validated core continues cooling while paused if the cooling path is independently powered or passive.

At 95 °C water enters a protective hold on new heat-producing admissions for dependent lanes until below 80 °C and acknowledged. Heat rejection may continue. Until phase support exists, retain excess energy and block unsupported operation, never clamp energy away or issue steam. Missing pump power gives zero flow. Lanes with sufficient air can continue. A shared trip affects only lanes depending on that loop. A broken required shell still follows D02 structural stops. Separate thermal, electrical, maintenance and structural reasons in the UI.

### Wear and safe service

Three records per installed module: process core, drive, auxiliary assembly. Persist cumulative equivalent paid ticks on the actual part, including when removed. Normal reference lifetimes 30, 25 and 35 active hours respectively, one hour = 72,000 ticks. First service at 1,800,000 paid ticks under nominal conditions. Proposed multiplier 1 below 75 °C, 2 from warning temperature up to trip. No idle, paused, unloaded or wall-clock wear. Alert at 80% and 95%, safe stop at 100%. No hidden recipe penalty. The old provisional GDD degradation curve is deferred for balance review.

Use D02 drain and isolation. At 100% a committed operation may be paused mid-cycle: permit a service-only swap of an equivalent qualified part while isolated, retaining operation ID, results, paid progress, reservations and thermal state. Prohibit capability changes, whole-module removal or job release until drained. This narrow exception prevents a drain deadlock. If equivalence cannot be proven, quarantine for recovery. One new part in, one worn part out, with verified return space. Never reset all three wear records. Replacement does not cool a hot module.

EV depot stocks real parts, schedules compatible replacements before expiry and reports missing spares or full returns. IV robots use the same service command, permissions and single reservation. Neither creates parts. Service must be idempotent across retries and competing workers.

## Proposed catalog

Ten functional equipment types. Variants do not increase this count. Use D02 ports, existing compatible pipes and D01 displays where verified.

| ID | Equipment | First use |
|---|---|---|
| TH01 | Passive fin assembly | HV air, section casing replacement |
| TH02 | Pump station | HV liquid circulation |
| TH03 | Section exchanger | HV separation of circuits |
| TH04 | Liquid radiator | HV rejection to ambient |
| TH05 | Reagent preheater | First useful heat sink |
| TH06 | Stationary service depot | EV stocked replacements |
| TH07 | Heat recovery steam generator | Second useful heat sink |
| TH08 | Condenser | Steam loop return |
| TH09 | Cooling tower | Larger district heat rejection |
| TH10 | Cryogenic refrigeration unit | Later powered low-temperature loops |

Eight candidate coolant profiles in progression order: treated water, water-glycol mixture, dielectric oil, GTIE high-temperature synthetic oil, molten nitrate salt, liquid nitrogen, liquid neon and liquid helium. These are design roles. Verify registry identity, material access, phase ranges and cost before enabling each. Reuse matching pack fluids. No universal best fluid. Never silently substitute ordinary water for a gated coolant. The prototype uses one verified water identity.

## Later thermal industry

First unlock an actual GTIE reagent conditioning step. Meter heat transferred into a finite feed batch and preserve its enthalpy. It may offset only the thermal demand of that GTIE step. Do not discount original map EU or make the first cooler require its own preheated reagent. Second unlock steam from separately debited water and sufficiently hot recovered heat. Reject insufficient source temperature even with a large total heat store. Require real output space, finite condensate return and measured losses. No automatic conversion of low-grade heat into unlimited power.

Before enabling steam, calibrate HU per mB against the highest supported actual steam-to-EU conversion and every energy source. Require strict net loss on all closed paths including pumps and refrigeration. If conversion cannot be bounded, leave that export blocked. Phase transitions conserve mass and enthalpy including latent heat. Frozen paths stop flow. Powered refrigeration rejects extracted heat plus equivalent work to a real sink. No subambient simulation using the prototype's nonnegative ambient-relative storage without a versioned migration.

## Persistence, SCADA and proof

Use D02 single-authority state and server thread. Store heat, fluid mass/identity, remainders, wear, outstanding service transaction, trips and acknowledgement state. Rebuild connectivity and payment eligibility on load. No forced chunks, catch-up, duplicated fluid drops, hot-loop reset by disassembly or silent loss when draining. Block dismantling hot or filled parts until a supported transfer exists. Unexpected destruction follows D02 orphan recovery. External ambiguity freezes the transaction for reconciliation.

A thermal tick must account for all heat as initial + generated + imported − exported − ambient rejection = final, with internal transfers canceling. Use checked arithmetic. Do not pay work when its heat update cannot be recorded. Schedule coupled state consistently with D02. Defer unsupported large graphs before running operations. Prototype caps: 4 sections per HV plant, 64 pipe segments per loop, 1,024 graph validation cells globally per tick. Profile before increasing.

SCADA exposes each module temperature, trend, generated/removed HU/t, branch flow and pressure budget, pump EU, coolant fill, service hours, cause, affected dependents and reset conditions. Show unknown measurements as unavailable. D01 alarms deduplicate incidents. Provide EN/RU/DE. Test real client and dedicated server with controlled fixtures. Track measured results separately from proposed thresholds.
