# D11 · Facilities, world candidates and first quests

[Rules](D11-planetary-industry.md) · [Delivery queue](D11-backlog.md). Proposed preview envelopes are width × height × depth in blocks. Validate actual host geometry, recipes, dimension IDs, adapter availability and original progression on the pinned pack before registration. All values and specializations are design candidates.

## PLAN-01 · Planetary AE2 Gateway

5×5×5 local frame, controller face, status display, EU and D04 network ports, separate intake and outbound buffers plus sealed reserve bay. Bind an existing authorized AE2 endpoint per site. The local controller neither creates channels nor grants long-range transfer. Begin with one supported item type. Enable fluids only after real ME fluid support. Show floor, local claims, committed exports, remaining quota and free space. Monitoring mode remains available before interplanetary AE2 unlocks.

Player task: deliver surplus plates to another authorized site while leaving 500 at origin. Pull the link during partial insertion. Retain unresolved quantities in local custody and resume only the outstanding balance. An untrusted endpoint or missing adapter disables export with a reason.

## PLAN-02 · Sealed Industrial Workshop

Starting 9×7×9 shell with seal monitor, service door, atmosphere input, pressure regulator, local power and optional storage. Expand by independently sealed bays. An intact envelope and verified local atmosphere permit compatible production. Model only GTIE processes and avoid overriding native player oxygen mechanics. Use bounded structure validation and invalidate on block changes. Missing sensors show unknown. Native restrictions continue to apply.

Compare ambient pressure and composition with each active process profile. Estimate daylight supply from the site's measured trace and existing valid energy sources. Forecast longest power deficit and required buffer, including service loads. Never create EU from a forecast. Example: 40 EU/t of essential load over 3000 ticks without generation needs at least 120000 usable EU before losses. A 90000 EU buffer leaves a 30000 EU shortfall. On a breach block atmosphere-dependent starts in that bay, preserve inventory and surface repair coordinates. Other sealed bays can continue within local limits. D03 still governs equipment heat.

## PLAN-03 · Modular Orbital Station

Physical 7×7×7 core at a verified orbital location with service spine, docking faces, EU input, local bus and accessible inventory. Core validates connected modules and shows available sockets and costs. Keep unique module ownership and validate a bounded connected graph on edits. Core alone supplies no research, goods or free storage transfers. Require actual original travel and orbital access. If the pack offers no supported location, disable orbital activation rather than inventing a dimension.

| First module candidate | Physical envelope | First useful operation | Failure behavior |
|---|---|---|---|
| Orbital laboratory | 7×5×7 | Compare a locally acquired sample with a surface D08 record and publish an orbital observation | Missing sample or evidence prevents publication |
| Materials bay | 9×7×9 | Finish an eligible D07 blank via a qualified GTIE orbital route | Unverified environment blocks the route |
| Assembly dock | 11×7×11 | Assemble a paid frame for another module from real inputs | Full output pauses work without repeating payment |

Allow any qualified module first, and later add the others. All three first modules must be buildable from existing surface-accessible components without the dock's own frame. The frame is an optional later route. Removing a connector isolates dependent modules and retains their custody. No unseen station work outside the D11 allowlist.

## PLAN-04 · Extraterrestrial Ecosystem and Stellar Bee

9×7×9 sealed habitat connected to a D10 physical apiary section, atmosphere controller, habitat reader, required game flowers, supply port and archive. Keep native Forestry outcomes and protected-stock rules. Isolate unsupported climates. No simulated Forestry ticks while unloaded.

1. Record actual visit and survey. Acquire a qualified local material through an approved original route in this world. Imported material or a previous Star Comb cannot prove origin.
2. Proposed D08 program gtie.research.d11.local_resource requires the local sample and a real processing observation followed by fresh confirmation in the same world. Proposed cost per run is 256 IPU work and 600 analysis ticks plus actual process costs. The archive binds resource key, owner, world and source evidence. No Stellar product is needed.
3. Validate a functioning physical apiary in that world with a permitted ordinary game colony. Record climate, flowers, pressure, required services and a completed local cycle. The player may prepare the habitat before completing research.
4. Match both evidence records by scope and world, recheck live habitat and D10 eligibility, then unlock a paid acquisition route for gtie.d10.stellar. Reuse the D10 identity. Neither a blueprint nor unlock alone awards a free specimen. Require supported game inputs independent of Stellar Bee and Genesis.
5. Star Comb plus paid reagent and qualified processing in the eligible world yields local concentrate. Original access, tier and further industrial processing remain required for a finished rare material. Reject cross-world substitution and repeated rewards.

## Survey presets

| Candidate location | First project example | What to compare |
|---|---|---|
| Moon | Sealed finishing shop or surface laboratory | Atmosphere service and storage cost across the measured daylight cycle |
| Mars | Local feedstock processing | Verified local inputs versus imported inputs and power |
| Venus | Atmospheric processing study | Available supported gases and cost of supplying missing components |
| Europa | Experimental habitat | Verified resources, required atmosphere and suitable game habitat |
| Orbit | Core with chosen specialist bay | Imported inputs, power availability and orbital prerequisites |

These are hypotheses, not declarations of GTNH properties. Populate a preset only for an existing verified location. Offer editable project choices at each site. D11 does not introduce general gravity, thermal or radiation modifiers. Future special recipes may use independently approved verified requirements.

## Quest branches

First real visit → record a site → choose a starter project → deploy from a manual dock. Then offer independent branches for surplus delivery, workshop resilience, first orbital module and local resource research. Require D05/D06 for automated deployment only. Keep earlier physical work valid. Accept prior legitimate events and grant each reward once. Use optional blueprints, comparison reports or decoration. No free world unlock, raw rare resource or bypass of original progression.
