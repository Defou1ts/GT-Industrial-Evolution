# D08 · First twelve research programs

[Rules](D08-scientific-research.md) · [Tasks](D08-backlog.md). This is the initial slice of the 100–200 study target. IDs use the stable prefix gtie.research.d08. followed by the key. All mappings and costs are candidate balance fixtures. The listed tier is a floor. Require all named systems, native permissions, actual host recipe access, research and equipment even if these arrive later. No research gates for basic D07 series.

N counts independent supporting runs. Each requires the listed sample or operating input. Add one fresh real confirmation of the chosen setting under the same acceptance rule, plus model holdouts if used. Charge the full listed IPU work and loaded analysis ticks per run including confirmation. Use D04 paid service units, accumulating partial grants until both work and time finish. Zero IPU means local analysis. Metered operation and actual samples cost extra. M allows model replacement, P allows probabilistic uncertainty. Other programs are deterministic. An optional branch marked * is outside core progression.

| Key | Tier and dependencies | Apparatus and sample per run | N and method | IPU / ticks | Acceptance and unlock |
|---|---|---|---|---|---|
| line | LV | Local meter, one real loaded recipe stream | 2, spaced vs continuous | 0 / 100 | Confirm selected EU/unit and units/min within 10%. Unlock comparison overlay |
| meter | MV, line | D01 sensor and local reference on same completed batch | 2, compare two loads | 0 / 200 | Energy discrepancy ≤5%, matching counts. Unlock calibrated multichannel probe |
| blank | MV, line, D07 first batch | Material Analysis Center, one traceable blank and journal per run | 2, same composition with different finish | 0 / 400 | Reproduce grade and quality within 5 points of selected run. Unlock optional finishing route for GTIE blanks |
| drive | HV, blank | Mechanical Testing Laboratory, one drive insert and test load | 4 P, paired standard and revised treatments | 0 / 800 | Two revised inserts meet required grade and reduce measured wear per cycle versus baseline. Unlock controlled finishing that reduces a measured D07 penalty at extra cost |
| heat | HV, meter | Thermal lab, D03 cooled loop and metered production batch | 2, steady and pulsed loads | 0 / 600 | Close measured heat balance within 5% including storage. Unlock heat saturation forecast |
| twin | EV, heat, D06 | Computing lab, frozen prediction and matching real run | 2, independent holdouts | 128 / 400 | Both within 5% on energy and throughput plus new real confirmation. Unlock bounded model repeats for that signature |
| dispatch | EV, twin, D04 | Research Center, budgeted D04 work order and completion log | 4 M, two queue policies | 256 / 600 | Forecast duration within 10% and no quota violations. Unlock queue delay estimates and optional dispatch advice |
| dielectric* | EV, blank, heat | Material Analysis Center, one D07 insulation coupon and loop trace | 4 P, two finish settings | 256 / 800 | Selected setting meets host insulation minimum and reproduces grade. Unlock additional GTIE ceramic finishing route |
| planner | EV, dispatch | Research Center, one mastered method trial with explicit caps | 2, replay two permitted settings | 512 / 800 | Both receipts match budgets and a fresh trial stays within all caps. Unlock bounded next-trial selection for mastered methods |
| fleet | IV, dispatch, D05 | Robotics lab, charged robot and fixed test cargo | 4 M, matched trips at two masses | 512 / 1000 | Confirm movement EU within 10% and preserve return reserve. Unlock payload-aware range forecast |
| resonance* | IV+, heat, native magic mastery | Aspect Engineering Laboratory, one paid infusion and stability trace | 4 P, two supported layouts | 768 / 1200 | Confirm stable output and account for every native input. Unlock hybrid material study with D09 |
| living* | IV+, resonance, blank, D10 collection access | Joint lab, one in-game specimen token and traceable D07 sample | 4 P, compare two fictional material grades | 1024 / 1600 | Match archive identity and reproduce target hybrid grade. Unlock joint magic/genetics project dossier |

## Implementation boundaries

- For twin the two supporting runs are the two required validation holdouts. Later M programs require a model qualified for their own metrics and configuration. Without it run every repeat physically.
- For paired runs require each setting represented by real data at least once. Confirmation always checks the selected setting against its measured baseline. A supporting comparison remains attached to the submission.
- For drive apply the improvement only to a documented avoidable penalty, clamped at zero, with the same material mass. Reject implementation if it duplicates scrap, changes GT recipes or guarantees a grade independent of inputs.
- Replay of a mastered protocol is available before planner. The planner study uses supervised trials. Neither study requires its own reward.
- Resonance and living are optional bridges pending D09 and D10 content bindings. Their input activities must be possible without their own unlocks. Do not register unreachable quests.
