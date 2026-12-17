# D13 · Seven Industrial Wonders | Design 1.0

[Seven project sheets](D13-wonders.md) · [Delivery queue](D13-backlog.md) · [GDD](../GDD-1.0.md)

Future late-game milestones. Keep the MV handoff intact. The seven GDD identities and the decisions below define scope. Proposed tuning, sizes, art direction, component names, timing, resource accounting and interfaces require D15 balance and pinned pack qualification. D14 owns the global experiment.

## Accepted decisions

| # | Player choice | Acceptance |
|---|---|---|
| 1 | Collider distributes acceleration by priority with manually fixed shares | Editing an unlocked weight cannot displace a fixed allocation |
| 2 | Genesis starts with a shared catalog | Eligible material, ecosystem and living-material programs can each be chosen first |
| 3 | Intelligence Core coordinates long-range production and research | Simultaneous programs respect every district grant and budget |
| 4 | Nexus benefits energy/cooling, computing/instruments, robots/rebuilding and genetics/ecosystems first | Expose four distinct applications, keep other sectors for later work |
| 5 | Elevator queues station frames and shipyard sections | Either can run first, real supply and throughput constrain both |
| 6 | Dyson groups use profiles and a protected reserve | Automatic balancing never allocates protected capacity |
| 7 | Reality Engine requires original endgame, components and a local acceptance run | Local success permits eligibility, never awards D14 |
| 8 | Fixed signature structures with cosmetic palettes | Swapping a qualified finish preserves function. Moving a required coordinate fails validation |
| 9 | A failed first launch restarts in full after repair | Even a failure at the last step repeats every check and test under a new attempt ID |
| 10 | All six premiere features | Physical activation, original audio, skippable camera, graphs, local lighting and permanent commemorations |

## Construction and identity

Exactly one activatable structure per (civilization UUID, wonder key). Reserve that key server-side before staging materials. Persist identity, anchor, dimension, template revision, owner, state, consumed inputs, attempt receipts and first-success record. A copied blueprint or duplicated controller cannot register another effect. Repair or relocation uses the same identity. Revoke old anchor authority before resuming at the new anchor. Preserve historical completion, suppress active benefits while invalid. No second plaque, stacking or mandatory upgrade tiers.

Order is free subject to real dependencies. The first six have no arbitrary numerical order. Each must have a legal route independent of the seventh. Require original GTNH endgame evidence for final Reality activation. Native world access, recipe, research and process requirements survive every bonus. AE2 remains the sole interplanetary logistics path. No wonder consumes another wonder.

D06 preview uses a versioned immutable coordinate mask with required structure, ports, service clearances, visual anchors and replaceable finish slots. Permit whole-template translation and declared rotations only. No resize, mirror, moved socket or geometry changes from D12. Finish replacements use a validated decorative allowlist and real inventory. Functional parts may never satisfy a cosmetic slot or vice versa. Preserve access lanes. D05 builds paid physical sections. D12 can schedule work inside grants. The owner authorizes first start. Keep the player informed of missing blocks by section, location and reason.

Validate sections in bounded server batches using revision counters and dirty-region invalidation. Unknown chunks are unverified. Never force-load or treat missing data as empty. For structures beyond the loaded area require reliable recorded revision evidence and live critical ports. Without trustworthy invalidation suspend affected effects. Recheck connected endpoints before every transition. No whole-world scans, independent per-block tickers or mandatory decorative filler. Generate the exact bill of materials from template masks before balancing.

## Commissioning protocol

| Stage | Server action | Player feedback |
|---|---|---|
| Ready check | Verify ownership, gates, template, sections and access | Highlight failing cells and missing evidence |
| Infrastructure | Verify EU headroom, real reagent supply, output capacity and subsystem connectivity | Display cost of one complete attempt and shortages |
| Trial | Run the wonder-specific paid test with real receipts | Display trace and measured deviation |
| Ignition | Energize physical sections in order and verify each response | Mark active section and elapsed ticks |
| Stabilization | Measure the declared variables across a full valid window | Show operating band, current values and remaining observation |
| Online | Commit unique first success, unlocks and reward intents once | Record final graph, achievement, plaque and history |

Preflight shortage blocks starting without spending a trial. Once started, any failed section, lost required supply or invalid measurement aborts the attempt safely. Show the first cause, affected location, cost already consumed and repair hint. Keep intact construction, reusable installed assemblies and diagnostic logs. Settle consumed EU and reagents exactly once. Release only provably unused reservations. No automatic retry by D12. After repair start from the first stage with a new attempt ID, including all paid trials. Never use an old passed stage to skip work.

A clean server pause may resume the same intact attempt after revalidation. A broken or ambiguous attempt cannot be counted as successful. Reconcile its receipts before allowing a restart. Client disconnect, camera skip and muted audio do not affect server state. After first success a normal loss of operating EU or reagents suspends active mechanics, while discoveries remain unlocked. Restore after full integrity and supply checks. No routine wear, no repeat premiere reward and no permanent output without power.

## Premiere and operator console

Synchronize stage, server start tick, anchor and sequence version to permitted observers. Animate emissive surfaces and physical section indicators in-world. Render lighting and atmosphere locally inside the declared envelope with bounded particles. Do not overwrite terrain or inventories. Supply original motifs and effects with asset provenance, optional subtitles and independent music, motion and lighting settings. A reduced-effects profile retains text, graphs and cues.

Offer a skippable exterior path with immediate return to normal view. Restore camera, controls and audio on skip, failure, death, unload, dimension change or disconnect. Avoid revealing unauthorized areas, loading remote chunks or teleporting the player. Missing scenery falls back to the panel. Late clients join at the current stage. A client replay uses recorded data with zero gameplay effects.

Console tabs: structure and supplies, launch, operation, history. Display measured values with units, target bands and timestamps. Unknown values never render as zero. Announce stabilization only on server confirmation. A unique event key drives achievement, one physical engraved plaque and one historical record. Full inventory leaves a pending claim. Use durable receipts on delivery, suppress duplicate replay and quarantine ambiguous delivery. Record first successful game tick, location, selected finish, attempt count, metered spend and telemetry reference. Localize EN/RU/DE.

## D14 boundary

Publish one versioned status per identity with civilization, current operational state, last qualified tick, structure revision, active program, input sufficiency, output metric, suspension reason and first success ID. D14 can request a fresh synchronized snapshot of all seven. An old first-success record cannot establish current operation. Check the original endgame and independent D12 evidence again. No global victory flag in D13. D14 decides duration, disruption handling and final recognition.
