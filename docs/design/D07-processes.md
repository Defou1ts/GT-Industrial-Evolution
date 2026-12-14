# D07 · Process catalog and fixtures

[Specification](D07-industrial-materials.md) · [Tasks](D07-backlog.md)

Six design families. MF01 is a concrete prototype recipe proposal. MF02–06 give bounded process routes, inputs, outputs, uses and qualification work. Exact item IDs, chemistry, tier sourcing, EU rates, quantities and material equivalents require pack validation. No claim of actual recipe registration or real material properties. Use original stations where verified and additive GTIE part recipes only. D02 never receives another recipe map through this document.

## MF01 · MV support and service stock

Resolve a safe existing alloy input first. Compare availability, mechanical role, material forms, recoverable vector and original gates. The former D01 proposal of 3 steel dust + 1 nickel dust → 4 alloy dust is a fallback candidate only when no original equivalent satisfies the role. Do not add both paths for convenience. A published D01 ID needs explicit compatibility mapping. No new ore.

One U denotes one certified ingot-equivalent of the chosen base. Map to actual verified GT material units before implementation. All durations are game ticks. Proposed station references describe required capabilities, not confirmed API names.

| Step | Input → output | Station candidate | EU/t × ticks |
|---|---|---|---|
| M1 | 4 U of qualified feed → molten charge of 4 U | Original fluid extractor, four serial operations aggregated here | 120 × 400 total |
| M2 | Charge 4 U + reusable blank mold → 4 common blanks | Fluid solidifier, repeated per blank | 120 × 400 total |
| S1 | 2 blanks → 1 formed structural profile | Forming press with verified die | 120 × 160 |
| S2 | 1 profile → 1 controlled-cooled profile | GTIE paid cooling operation | 120 × 120 |
| S3 | 1 cooled profile → 1 finished brace | GTIE finishing operation | 120 × 120 |
| D1 | 2 blanks → 1 rough drive sleeve | Forming press with sleeve die | 120 × 200 |
| D2 | 1 rough sleeve + 250 mB verified coolant → 1 quenched sleeve + 250 mB spent coolant | GTIE paid treatment | 120 × 160 |
| D3 | 1 quenched sleeve → 1 finished service sleeve | GTIE finishing operation | 120 × 160 |
| Q | 1 finished part → 1 categorized part or reject | GTIE inspection, once per part in this fixture | 30 × 40 |

Candidate split lot: 4 U → 4 blanks → 1 brace + 1 sleeve. Nominal line EU = 120 × (400+400+160+120+120+200+160+160) + 2 × 30 × 40 = 208,800 EU. This excludes upstream materials, infrastructure, transport, molds and station overhead. Require actual input, paid time and spent-coolant return room. The fixture assumes all metal retained through forming. If a verified process produces chips, reduce retained material accordingly. Never issue free extra metal. If molten analog or station is unavailable at MV, report the actual conflict and review an original equivalent route. No silent free conversion.

Bootstrap proposal: one MV Finishing Bench with a paid treatment mode, a finish mode and inline metrology. Candidate construction via original MV Assembler with MV hull, original MV sensor, MV motor, two MV circuits and two qualified structural plates. No D07 finished part as a prerequisite. Use original station equivalents where they meet the full behavior. A separate dismantling mode requires empty output space and an explicit eligible spent input. No new host capability for original recipes.

### Quality test profile

Prototype records the die path completed, treatment profile achieved and finish passes paid. A required step omitted is invalid. All rows below describe completed qualified routes. Never roll a random score.

| Measured field | Penalty options |
|---|---|
| Forming | calibrated die 0, regular die 5, validated coarse tooling 15 |
| Treatment | tight profile 0, nominal profile 5, off-target recoverable 20 |
| Finish | verified second pass 0, one normal pass 5, rough pass 15 |

Ordinary MV baseline 5+5+5 gives 85 Standard. Coarse + nominal + rough gives 65 Utility. Coarse + off-target + rough gives 50 Reject. Calibrated + tight + two passes gives 100 Precision. A second pass repeats the original finish cost before inspection. Advanced profiles require actual paid tooling and controlled processes, never a free quality switch. If the bench cannot observe a signal, do not expose that profile. Independent boundary tests feed 59/60/79/80/94/95 into the sorter. Keep downstream identity finite. Standalone GT station outputs must use verified intermediate forms or actual event evidence, never assume historical machine conditions from the input item's presence.

### Recovery fixture

Each spent fixture part carries at most 2 U. Use 9 subunits per U for this synthetic example. A spent brace returns 12 of 18 base subunits, a sleeve 9 of 18. Return from the split batch is 21 of 36, losing 15. Represent this as 2 U plus 3 compatible small units only if the actual material supports exact conversion. Otherwise round down and expose extra loss. Rejects have an independent conservative ceiling, never more than 9 of 18 in this fixture. No nickel separation from an unspecified GT alloy. Recycler input must be a proven spent/reject variant. Disallow credit through both component removal and whole-assembly recycling.

## MF02 · HV wear-resistant drive composite

Compatible MV carrier plus qualified wear-resistant insert feed → compacted insert → bonded drive liner → controlled treatment → precision finishing → inspection → D02 actuator sleeve. Keep the MV carrier in budget drives and as an advanced input. A spent composite yields only conservatively proven carrier material after loss, with no intact insert. Show new-part BOM and recovered mass. No unapproved wear multiplier. Test that the first HV line runs from original HV tools without an advanced D02 plant and that replacing a sleeve does not refresh other D03 components.

## MF03 · EV electrical ceramic

Qualified ceramic feed and binder → formed green blank → binder removal → controlled firing → surface finish → inspection → insulating spacer for GTIE power couplers and computing equipment. Use existing ceramic forms if equivalent. Require paid firing, actual station heat capability and original voltage limits. Grade is not an automatic voltage upgrade. Account for process residue without duplicating binder. Lacking a verified electrical rating blocks substitution. Test the case of a high quality spacer with an inadequate voltage class.

## MF04 · IV lightweight robot structure

Original qualified light alloy stock + verified fiber reinforcement → formed frame rails and prepared reinforcement → bonded panel → controlled cure → trim and inspection → D05 chassis structural kit. Candidate reference, light and ultra-light profiles use the movement model in the main document. Require the actual mass table, compatible mounts and a fresh return-range quote at dock. Existing IV chassis remains usable at reference mass. Do not change payload or flight access. Recover only proven base material, never a complete robot or its battery. Test both chassis, empty and loaded, and a policy rejecting a heavier fallback.

## MF05 · Thermal service materials

Original rated sheet/tube feed + compatible liner → formed tube → joint treatment → seal and finish → inspection → exchanger tube pack or loop seal. First supported fittings must be producible without the cooled installation they enable. Verify working fluid, rated temperature, pressure and actual D03 service envelope. Unknown compatibility blocks substitution, including nominally superior materials. Drain safely before removing fluid-bearing parts. Never recover both trapped coolant and a filled component. Test a physically compatible seal rejected for the wrong coolant. Advanced ratings only after D03 phase model support.

## MF06 · Late hybrid materials

Prequalified structural substrate + separately earned ichor derivative + separately earned biological component → prepared substrate → authorized arcane binding → biofunctional layer → stabilization → inspection → hybrid insert. Reserve exact branch-specific reagents and preserve original magic-energy and genetic requirements. The route describes a late GTIE crafting dependency only. D09/D10 own ingredient identity and actual production. No guessed substitutes or free conversion between magic and EU. This route cannot bootstrap its own first reagent. Dismantle to a bounded inert substrate fraction only. Test absence of either prerequisite, loss of access mid-order and no regenerated magical or biological feedstock.

## Coverage required before declaring a family playable

Resolve actual pinned items, forms and amounts. Record the earliest obtainable path and negative cases for unsupported lower tiers. Verify tooling retention, paid inputs, by-products, deterministic versus variable output contracts, material vectors, import compatibility and absence of original recipe edits. Evaluate the complete mandatory recipe graph with certified initial feeds. A recycling loop cannot be the only entry to a required material.
