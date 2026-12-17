# D11 · Planetary Industry | Design 1.0

[Facilities and sites](D11-facilities.md) · [Delivery queue](D11-backlog.md) · [GDD](../GDD-1.0.md) · [D04](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/20) · [D05](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/22) · [D06](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/24) · [D10](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/32)

Future milestone after Digital, Robotics and Architect dependencies. Preserve the active MV handoff. No new dimensions, shortcut flights, free chunk loading or alternate interplanetary item transport. Numbers, names, scoring and implementation defaults below are proposals for pack qualification.

## Player decisions

| # | Commitment | Player-visible acceptance |
|---|---|---|
| 1 | Select an initial project by purpose | After a legitimate landing choose survey, production, research or habitat without a fixed starter factory |
| 2 | Compare surveyed sites by unit cost after visiting | Only visited worlds with surveyed sites qualify. Show feasibility and component costs |
| 3 | Manual dock first, automated kits later | A successful manual deployment and the technology gate precede use of a physical kit |
| 4 | Pressure and composition, daylight and solar availability, local resources and ecosystem requirements | Each changes a bill of materials, operating cost or eligibility. No general gravity, radiation or temperature tax in this slice |
| 5 | Keep a fixed local reserve, export surplus via AE2 | A concurrent request cannot spend the same surplus twice |
| 6 | Per-workshop outage profiles | Protect critical services before ordinary production |
| 7 | Limited unloaded GTIE batches | Prepaid inputs, server tick deadline, finite output and reconciliation on load |
| 8 | Physical orbital core with selectable first module | At least two valid alternatives when gates permit. No universal mandatory first module |
| 9 | Stellar Bee after local research and a local apiary check | Both receipts must name the same eligible world |
| 10 | Four priority facilities | AE2 gateway, sealed workshop, modular station and off-world ecosystem |

## First expedition and site economics

A trusted server event records original access, actual arrival, team, world identity and adapter version. A blueprint cannot confer access. Require an authorized local survey for every candidate site. Store site bounds, measured atmosphere, solar trace covering day and night, available resources, habitat support and timestamps. Unknown fields remain unknown. Invalidate changed conditions and require an updated survey before execution. Do not scan unloaded terrain.

Select a product, target throughput and planning horizon in D06. Exclude inaccessible, infeasible or incomplete plans from automatic ranking. Show the reason next to each. For feasible sites show the raw resource vector and optional common cost using a player-selected price table. Unit cost = (allocated construction cost + consumed inputs + measured energy cost + upkeep + supported AE2 operating cost) / useful delivered units over the horizon. Use one table and horizon for every candidate. Never price missing values at zero, count internal transfers twice or include protected stock as delivery. A score has no currency effect. Tie-break by stable site ID. Allow manual choice.

Example for the same 1000 delivered parts. Site A costs 400 setup + 600 operations, site B costs 100 + 1100. A costs 1.00 per part versus B at 1.20. At 100 parts with the same setup costs and proportional operation costs, B costs 2.10 versus A at 4.60. Offer each site's break-even estimate only if costs are comparable.

Choose starter blueprint → reserve real materials → manually place powered D05 dock on first expedition → approve bounded D06 plan → check route, return charge, tools, ownership and stock per step → expose first production receipt. Later a physically delivered kit can erect the dock and approved starter footprint on a visited, surveyed site. Require prior manual success, technology and local launch authority. Consume kit components exactly once. When obstructed, pause at the last paid step and show the conflicting block. No automatic travel, new world unlocks or unauthorized demolition.

## Local exports and network loss

D04 controls orders. Existing qualified AE2 links alone move goods across worlds. Use local intake, protected stock and outbound staging with separate custody. Define per resource and site a player-set nonnegative floor, optional export quota and window. The floor protects against export. Authorized local consumption may draw it down. No forecast changes the floor. Never expose protected slots directly to ME extraction.

For on-hand stock S, floor F, outstanding local claims L and unwithdrawn export claims H on disjoint quantities, available = max(0, S − F − L − H). Grant the minimum of available, requested, remaining quota after holds and actual staging capacity. Count staged goods outside S. Under one server ledger lock recheck access, stock revision, floor, quota and connection before physical withdrawal. Update S and H together. Use unique transfer receipts and charge each confirmed quantity once. Revalidate unsent batches if the floor rises. Retain uncertain transfers for reconciliation. Imported items never automatically bounce back to their source.

Fixture: 1200 on hand, floor 500, local claims 200 and outstanding exports 100 leave 400. Two requests of 300 can obtain 300 and 100 at most. With 250 remaining quota they share at most 250. Below floor, stop exports, show shortfall and let the owner arrange resupply.

Distinguish loaded network loss from unloaded execution. When a loaded link fails, stop remote requests and exports, settle only verified movements and use local stock. Workshop profiles are immediate safe stop at the native boundary, finish paid cycles only, or local continuation to configured limits. Serve life support and other explicitly critical loads first. Within a priority use age and stable ID. Respect D03 safe stops. For insufficient critical power show which services cannot be sustained. Reconnect in order: reconcile receipts, remeasure stock, restore services, recompute quotas, resume eligible orders. Never replay a whole parent order.

## Unloaded work protocol

1. Opt in per supported GTIE recipe while fully loaded. Default off. Require a deterministic self-contained station with bounded outputs, trusted structure revision, and a single authoritative server ledger. Exclude native GT, Forestry, D10 colony simulation, rituals, robots, construction, AE2 transfers, active research confirmation and any operation needing live world conditions. Unqualified jobs pause.
2. At a clean cycle boundary lock the controller generation. Stage prepaid inputs, EU, upkeep, compute and worst-case output space for a finite run. Persist job ID, recipe hash, owner, site, structure version, generation, costs, tick start, expiry and escrow. Verify the custody handoff before suspending local execution. If unload races preparation, pause and reconcile. Never allow a live tile and virtual job to own the same cycle.
3. Use monotonic persisted server ticks only. No wall-clock or offline credit. Completed cycles = min(requested, funded, output slots in cycles, floor(min(elapsed ticks, time cap) / cycle ticks)). Deduct all relevant costs once per completed cycle. No extra work from reload. Queue by fair cursor with bounded per-tick work. Keep results inaccessible until local reconciliation. Expiry stops work without renewal.
4. On first reload block local starts, verify identity, access, structure and ledger generation. Reconcile only the delta since the last durable receipt. Deliver once into reserved local capacity and return proven unused escrow. Discard incomplete cycle progress under this prepaid whole-cycle model. If full, wait. If ownership, recipe, structure or custody is uncertain, quarantine for recovery. No refunds from guessed balances. Return control to the local machine only after settlement.
5. Fixture: 20 requested, 12 funded, 10 output spaces, 200 ticks per cycle, 1500-tick limit, loaded again after 6000 ticks. Reserve 10 feasible cycles at admission. Credit 7, release 3 unused allocations. Reload twice and restart at every write boundary. Total stays 7. A disconnected ME link cannot collect virtual output. Unloaded workshops sharing a live critical dependency remain paused.

## Planetary OS

Show surveyed sites and assumptions, deployment progress, local stock/floor/held/exportable amounts, link state, per-shop policy, priority, local runway, escrow, expiry, last synchronized tick and exact stop reason. Flag stale remote views. D12 can consume these signals only within user authority. An autonomy score is still an open proposal. Provide localized EN/RU/DE actions and server-authorized commands. No public readiness claim from a design or simulated fixture.
