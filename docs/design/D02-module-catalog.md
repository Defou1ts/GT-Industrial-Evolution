# D02 — Production module catalog and upstream compatibility

**Version:** 1.0, 14 December 2026. Companion to [D02 specification](D02-modular-manufacturing.md) and [backlog](D02-backlog.md).  
**Catalog target:** 32 distinct production processes, four process families, five factory families.  
**Actual status:** all 32 map symbols source-verified; no new GTIE module adapter or gameplay test is claimed by this document.

## 1. Evidence baseline

GTIE's [pinned dependencies](https://github.com/Defou1ts/GT-Industrial-Evolution/blob/0c8375ccba10786f674ac1f5f5571b518bc0c392/dependencies.gradle) select GT5-Unofficial **5.09.54.265**. The inspected upstream commit is **bb00f3f1023e20d3cce84cf09abb442d22a3a5a5**. Exact fields below were read in [RecipeMaps.java](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/recipe/RecipeMaps.java).

This is source inspection, not compilation, runtime certification or full-pack validation. A declared map exists; that alone does not prove a safe new host implementation. The implementation must recheck the full installed pack manifest and its effective recipe registry, including permitted pack modifications.

IDs below are stable **design IDs**. Proposed registry keys use gtie:module_<name>. They are not allocated GregTech numeric MTE IDs. Tier variants count as the same process type.

Every row inherits D02's original-semantic, one-lane, output-reservation, permission, save/reload and progression requirements. The minimum tier column is the family's initial access, not permission to run every recipe in its map at that tier.

## 2. Catalog — 32 production module types

### Fabrication — 11 types, family starts at HV

| ID | Player-facing process | Proposed key suffix | Exact RecipeMaps field | Extra compatibility work |
|---|---|---|---|---|
| F01 | Bending / Гибка | bending | benderRecipes | Preserve selector configuration and exact input counts |
| F02 | Wire Drawing / Волочение | wire_drawing | wiremillRecipes | Reference voltage, duration and concrete material variants |
| F03 | Cutting / Резка | cutting | cutterRecipes | Real executable map, coolant/fluids and every output; no cutterFakeRecipes |
| F04 | Compression / Прессование | compression | compressorRecipes | Preserve special compression/metadata gates; no implosion/neutronium map |
| F05 | Extrusion / Экструзия | extrusion | extruderRecipes | Per-lane actual extrusion shape, non-consumed tooling where original requires it |
| F06 | Hammering / Ковка молотом | hammering | hammerRecipes | Original material forms and any chance behavior |
| F07 | Turning / Токарная обработка | turning | latheRecipes | Main output and material by-products separately retained |
| F08 | Forming Press / Формовка | forming_press | formingPressRecipes | Dynamic naming/security/NBT backend; block unverified subtype before consumption |
| F09 | Electric Furnace / Электроплавка | electric_furnace | furnaceRecipes | Actual furnace backend/smelting registry; not EBF |
| F10 | Alloy Smelting / Сплавление | alloy_smelting | alloySmelterRecipes | Real mold/combination semantics; not a generic alloy generator |
| F11 | Packaging / Упаковка | packaging | packagerRecipes | Packing conditions and output identity; does not include Unpackager |

The first delivered process pair is F01/F02. Other types follow only after the shared executor and their own compatibility adapters are proven.

### Refinery — 11 types, family starts at EV

| ID | Player-facing process | Proposed key suffix | Exact RecipeMaps field | Extra compatibility work |
|---|---|---|---|---|
| R01 | Mixing / Смешивание | mixing | mixerRecipes | Basic map only; no mixerNonCellRecipes substitution |
| R02 | Chemical Reaction / Химическая реакция | chemical_reaction | chemicalReactorRecipes | Basic reactor constraints; no automatic Large Chemical Reactor map |
| R03 | Electrolysis / Электролиз | electrolysis | electrolyzerRecipes | All item/fluid results and container rules; no non-cell variant |
| R04 | Centrifuging / Центрифугирование | centrifuging | centrifugeRecipes | All possible fractions, probabilities and containers; no non-cell variant |
| R05 | Distillery / Простая дистилляция | distillery | distilleryRecipes | Original selector/fraction behavior; not the Distillation Tower |
| R06 | Fluid Extraction / Извлечение жидкости | fluid_extraction | fluidExtractionRecipes | Exact fluid identity and quantities, remaining outputs |
| R07 | Fluid Solidification / Формование из расплава | fluid_solidification | fluidSolidifierRecipes | Actual mold per lane and full fluid cost |
| R08 | Fluid Heating / Нагрев жидкости | fluid_heating | fluidHeaterRecipes | Original process EU and fluid result; no invented thermal-energy rebate |
| R09 | Chemical Bath / Химическая ванна | chemical_bath | chemicalBathRecipes | Chance outputs, reagent use and worst-case output capacity |
| R10 | Autoclave / Автоклав | autoclave | autoclaveRecipes | Fluid/solid inputs and original chance behavior |
| R11 | Fermentation / Ферментация | fermentation | fermentingRecipes | Basic fermenter map only; no BartWorks bacterial-vat capability |

Upstream registration of fermentingRecipes can also create entries for the bacterial vat. GTIE consumes the selected registered map; it must not replay that registration transformer or acquire the other machine's profile. R11 is industrial automation of an original process, not the complete future GTIE genetics/bioreactor branch.

### Ore and raw-material processing — 6 types, family starts at EV

| ID | Player-facing process | Proposed key suffix | Exact RecipeMaps field | Extra compatibility work |
|---|---|---|---|---|
| O01 | Maceration / Дробление | maceration | maceratorRecipes | Original ore yield and by-products; no factory luck bonus |
| O02 | Ore Washing / Промывка руды | ore_washing | oreWasherRecipes | Water/other inputs and separate outputs |
| O03 | Thermal Centrifuging / Термальное центрифугирование | thermal_centrifuging | thermalCentrifugeRecipes | Map declares amperage 2; preserve actual host power semantics |
| O04 | Sifting / Просеивание | sifting | sifterRecipes | Multiple chance outputs; full result reservation and durable rolls |
| O05 | Electromagnetic Separation / Электромагнитная сепарация | electromagnetic_separation | electroMagneticSeparatorRecipes | Chance fractions and original material matching |
| O06 | Extraction / Экстракция сырья | extraction | extractorRecipes | Item extraction only; not R06 fluid extraction and not new ore generation |

Ore Processing also accepts appropriate raw-material processes from this explicit list. It does not automatically import every machine whose name contains “ore.”

### Advanced Manufacturing — 4 types, family starts at IV

| ID | Player-facing process | Proposed key suffix | Exact RecipeMaps field | Extra compatibility work |
|---|---|---|---|---|
| A01 | Assembly / Сборка | assembly | assemblerRecipes | Original inputs/fluids/metadata, dynamic printed-page NBT; not Assembly Line |
| A02 | Circuit Assembly / Сборка схем | circuit_assembly | circuitAssemblerRecipes | Real original cleanroom and recipe gates, not a generic “IV casing” predicate |
| A03 | Laser Engraving / Лазерная гравировка | laser_engraving | laserEngraverRecipes | Actual reusable lens and all environment/metadata conditions |
| A04 | Polarizing / Поляризация | polarizing | polarizerRecipes | Exact material transformation and original machine requirements |

A process can exist in original GT long before the new family unlock. This is intentional: the original machine remains the way to perform it before that GTIE factory is available.

### Nexus — fifth family, no duplicate catalog count

The ZPM Megafactory Nexus accepts explicitly qualified Fabrication sections F01–F11 and Advanced sections A01–A04. Each section retains its original family/material/process rating. Refinery and Ore sections are not permitted inside Nexus in D02.

Nexus is therefore a specialized integrated mechanical/component-production plant. It needs chemical reagents and processed materials from the other enterprises. It neither becomes a universal machine nor counts reused modules twice. All 32 process types remain usable in their own families.

## 3. Factory parts and component model

The following are construction/support content, **not additional production-module types**:

- Five family controllers, with certified higher-tier variants as needed.
- Family-rated structural casings and section spine/channel blocks.
- Four-bay section geometry, end caps and certified service/isolation boundaries.
- Item/fluid input and output port assemblies.
- Buffer assembly, optional additional buffer utility block.
- Process Core, Module Frame, Manufacturing Mainboard, Power Coupler and Actuator Assembly.
- Recipe-tool slot support for actual molds/lenses/circuit selectors.
- Local controller screen and optional physical status face.
- D03-ready service/thermal ports, only when the corresponding profile is implemented.

Keep the existing D01 electronics where compatible. A new name alone is not a reason to introduce another interchangeable circuit. New manufacturing components must express a real capability or construction requirement.

Each completed module contains one process core, one mainboard, one power coupler, one frame and two actuator assemblies. Its runtime identity is assigned on placement. Carried module items may preserve verified component types/tiers and local settings, but never an active operation, stored EU, buffer contents, a world UUID or another plant's reservations.

Original recipe tooling belongs to a lane's actual tool allocation. It is distinct from structural actuator assemblies and is not fabricated by the module controller.

## 4. Proposed construction recipe contracts

These are **explicit starting BOMs for implementation**, not asserted balanced GTNH recipes. Resolve every original item/material through the actual pinned registries and check availability in the full pack. If the target tier cannot produce an ingredient, record the issue; do not silently substitute a cheaper item.

T means the module's intended hardware tier. Nominal recipe EU/t comes from the pinned GT voltage table's normal recipe value for T; do not invent a new voltage table. All outputs below are one unless specified. Bootstrap uses **original GT machines**, so crafting GTIE infrastructure never requires the finished GTIE factory itself.

| Constructed item | Candidate input contract | Original processing station / duration |
|---|---|---|
| Module Frame T | 6 structural plates T + 1 structural frame T + 4 structural screws T | Assembler T / 200 ticks |
| Manufacturing Mainboard HV | Reuse D01 Mainboard II as the named compatible part | Preserve D01 recipe |
| Manufacturing Mainboard T above HV | 2 original circuits T + 2 structural plates T + 4 fine conductor wires T + 1 data transceiver | Assembler T / 300 ticks |
| Power Coupler T | 1 original transformer item with certified T interface + 2 insulated cables rated T + 2 structural plates T | Assembler T / 200 ticks |
| Actuator Assembly T | 1 original electric motor T + 1 original electric piston T + 2 structural rods T | Assembler T / 200 ticks |
| Process Core process/T | 1 original empty machine item of that process and certified T + 2 structural plates T + 1 actuator assembly T | Assembler T / 400 ticks |
| Production Module process/T | 1 matching process core + 1 module frame + 1 mainboard + 1 power coupler + 2 actuator assemblies | Assembler T / 400 ticks |
| Buffer Assembly T | 1 original GT item input bus T + 1 original GT fluid input hatch T + 1 conveyor T + 1 pump T + 2 structural plates T | Assembler T / 200 ticks |
| Manufacturing casing, batch 4 | 6 structural plates T + 1 structural frame T + 2 structural screws T | Assembler T / 200 ticks |
| Channel segment, batch 4 | 2 structural plates T + 2 original item pipes T + 2 original fluid pipes T + 1 conveyor T | Assembler T / 200 ticks |
| Section isolation boundary | 1 certified family casing + 1 mainboard + 1 power coupler + 1 actuator + 1 sensor T | Assembler T / 400 ticks |
| Family controller T | 1 original machine hull T + 2 mainboards + 2 data transceivers + 1 sensor T + 2 structural plates T + 1 family qualification component | Assembler T / 800 ticks |

The buffer's numerical capacity is the proposed engineered capacity in D02, not a claim that the donor bus/hatch already provides that exact space or layout. Resolve the actual empty bus/hatch items and their construction costs; verify the resulting capacity/cost before enabling the recipe. A missing reference item blocks the recipe; a generic predicate accepting arbitrary filled inventories is not an implementation.

Proposed structural-material ladder: HV stainless steel; EV titanium; IV tungstensteel; LuV HSS-G; ZPM naquadah alloy. These are **candidate ingredient choices**, not source-verified availability at those tiers. Verify actual material form names and production gates. D01 Reinforced Industrial Alloy can be used in the initial shared non-pressure shell where its certified role permits, but not as a silent substitute for later process requirements.

Proposed conductor choice is likewise a certified original wire/cable capable of T, selected from the actual pack. Do not make “any cable” match a high-tier part. Record exact resolved registry/ore-dictionary identifiers, counts, fluids, selectors, EU/t and duration in machine-readable recipe definitions during the construction task.

Proposed family qualification component:

| Family | Qualification input and additional unlock condition |
|---|---|
| Fabrication HV | Original HV Bender; existing D01 single-district mastery event |
| Refinery EV | Original EV Chemical Reactor; completed real original fluid-processing operation |
| Ore EV | Original EV Ore Washer; completed original ore-processing operation |
| Advanced IV | Original IV Assembler; original conditions for any required downstream recipes still checked separately |
| Nexus ZPM | One real ZPM Fabrication controller and one real ZPM Advanced controller; both family milestones already earned |

Consumed original machines/controllers are actual items, not a scan that unlocks infinite free copies. Exact machine variants must exist in the pinned pack; if not, the relevant tier variant is unsupported until a reviewed equivalent construction path exists. Do not copy a later complex's high-tier recipes into an earlier basic donor.

Nonempty, charged, foreign, malformed or identity-bearing machine items must not be consumed by these recipes in a way that deletes or launders contents. Normal recipes use pristine items. If component extraction/reassembly is offered, verify conservation and never output both a finished module and its full component set.

Process Core is the capability-bearing part. Replacing only the mainboard cannot raise the process core, frame or power rating. Whole-module replacement and per-component changes use the same drain/revalidation workflow.

### Initial content delivery

MM-008 resolves the **HV subset only**: Fabrication controller, one section's exact parts, F01/F02 modules and the needed components. Later catalog tasks resolve their own tier BOMs as they become executable. This is an implementation order, not permission to ship a supposedly complete D02 with only two craftable modules.

All quantities are outputs of a single construction operation. Check recipe matching uniqueness and selectors in the actual pack; never choose a selector merely because it was unused in a minimal dev classpath.

## 5. Exact compatibility pitfalls from upstream

### 5.1 A generic map executor would bypass real host requirements

[MTEBasicMachine](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/metatileentity/implementations/MTEBasicMachine.java) enforces conditions in addition to map lookup, including cleanroom and other special requirements. Cleanroom validity and cleanness are part of real behavior; a sealed GTIE casing does not stand in for an original cleanroom.

[ProcessingLogic](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/logic/ProcessingLogic.java) has a permissive base recipe-validation hook. A GTIE adapter must supply its verified checks before consumption. Some later processing hooks run after input use; do not rely on a late failure to be automatically reversible.

If a valid cleanroom reference cannot be established for the new physical host, those recipe subtypes remain UNSUPPORTED_REQUIREMENT. Tests must also cover a room becoming invalid while work is active, using the documented original requirement and D02 safe-pause policy.

### 5.2 Recipe semantics exceed the visible input/output list

[GTRecipe](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/util/GTRecipe.java) contains separate probabilistic input/output semantics for both items and fluids. It also carries matching/metadata behavior. Preserve them instead of converting an expected value into guaranteed items.

[GTRecipeBuilder](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/util/GTRecipeBuilder.java) encodes special environment requirements. [GTUtility](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/util/GTUtility.java) constructs configured circuit inputs as nonstandard count conditions. A zero-count recipe condition must not disappear when normalizing stacks.

Per-lane reusable-tool requirements are a D02 physical allocation rule. Follow actual consumability from the certified recipe/host; do not assume every object called a catalyst is reusable.

### 5.3 Hidden helper parallelism

[ParallelHelper](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/util/ParallelHelper.java) expands its effective parallel limit for sub-tick overclock and batch processing. D02 expressly disables this amplification. The helper's visible parallel argument alone is not a proof.

[OverclockCalculator](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/util/OverclockCalculator.java) has configurable regular/perfect/heat/amperage behavior. Use the actual reference host, not whichever settings are most generous. Clamp execution to at least one tick per physical lane, without manufacturing multiple outputs to compensate for the clamp.

### 5.4 Dynamic backends are not safe generic previews

- [FurnaceBackend](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/recipe/maps/FurnaceBackend.java) derives actual furnace recipes from the smelting registry.
- [FormingPressBackend](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/recipe/maps/FormingPressBackend.java) has generated naming/security/NBT behavior.
- [AssemblerBackend](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/recipe/maps/AssemblerBackend.java) can carry printed-page NBT into output and has cache restrictions.
- [UnpackagerBackend](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/recipe/maps/UnpackagerBackend.java) illustrates random output selection during lookup. It is excluded from the initial catalog.

Do not run these backends against live inventories from hover, preview or repeated “can craft?” checks. Cache only certified stable results and persist committed outcomes. A backend-sensitive module cannot be labeled fully supported while its dynamic subtypes are silently ignored.

### 5.5 Similar names do not imply equivalent machines

Basic reactor, mixer, centrifuge and electrolyzer maps are distinct from multiblock or cell-free variants. The catalog chooses the basic maps deliberately.

[MTEDistillationTower](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/common/tileentities/machines/multi/MTEDistillationTower.java) uses physical layer/output behavior. A small R05 Distillery module cannot replace it by returning all fractions.

[MTEElectricBlastFurnace](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/common/tileentities/machines/multi/MTEElectricBlastFurnace.java) validates real coil/heat behavior and uses host-specific processing. F09 Electric Furnace cannot use its map or claim its outputs.

## 6. Explicit initial exclusions

The following are outside this D02 catalog, without altering their original machines:

- Fake/display maps, Assembly Line visual maps and unrestricted arbitrary recipe-class execution.
- Distillation Tower, Large Chemical Reactor, non-cell multiblock variants, cracking and pyrolysis profiles.
- Electric Blast Furnace, plasma forge, fusion and energy/fuel generation.
- Implosion/neutronium compression, nanoforge, PCB/nanochip specialized factories.
- Water purification stages, specialized chemical-plant catalyst/casing tiers.
- Research/scanner execution, particles/collider, space projects.
- Unpackager's dynamic random matching and generic container/canner automation.
- Magical, genetic and third-party add-on recipes without a separately approved compatibility profile.

Future detailed designs can add certified modules without violating the 20–40 initial target. That requires physical requirements, economy and actual adapter evidence, not a wildcard registry scan.

## 7. Qualification record per process

Each implemented row must supply:

1. Stable process ID, exact map field and upstream/pack pin.
2. Reference host and supported recipe metadata/subtypes.
3. Component construction recipe with real resolved inputs and survival gate.
4. Actual positive recipe fixture and every relevant negative requirement fixture.
5. Exact duration, paid EU, outputs, tools, NBT, chance and container comparison.
6. Full-output refusal before consumption and durable output reservations.
7. One-lane proof with batch/sub-tick helpers, voltage changes and duplicate hardware.
8. Save/reload, route change, cancel/drain and uncertainty behavior.
9. Client diagnostics, original assets and EN/RU/DE coverage.
10. Dev/full-pack verification status and explicit unsupported cases.

Check original recipe registry semantics before and after D02 registration. New GTIE construction entries are allowed; original records, inputs, outputs, requirements and machine behavior must remain unchanged.

