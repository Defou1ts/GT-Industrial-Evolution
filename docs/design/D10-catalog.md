# D10 · Facility and content catalog

[Behavior](D10-industrial-genetics.md) · [Tasks](D10-backlog.md) · [D07](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/26) · [D08](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/28) · [D09](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/30)

Candidate implementation data only. Verify game registries, exact APIs, host support, capacity, costs and unlock tiers before enabling any entry. Prefix internal keys with gtie.d10. Retain save migrations for renamed keys. Dimensions are preview envelopes in blocks, width × height × depth.

## Five priority systems

| Key and proposed gate | Structure | Inputs → outputs | Critical constraint |
|---|---|---|---|
| service · MV | 3×3×3 station with hive face, local chest, protected drawer and EU input | Native completed items → sorted stock and service log | No pair selection required. Separate locked drawer from exposed output |
| pairs · HV | Side console at service station | Authorized item references + player goal → approved native work order | Preview is free of item mutations. Original machine owns odds |
| archive · EV | 3×4×3 repository with reader, D04 terminal and local cache | Analysis receipts → collection records and indexes | ACL-scoped sync. Keep MV reserve local during outage |
| studio · IV | 5×5×5 editor with verification slot, supply, power and output | Compatible confirmed selection + paid game items → authorized game item and receipt | No creative NBT injection. Disable writes without validated host integration |
| apiary · HV onward | 3×3×3 controller, one or more 7×5×7 physical sections with habitat reader, product port and EU hatch | Occupied slots + habitat service → actual combs and native products | Each section owns one climate, capacity and paid event ledger |
| habitat · EV onward | 1-block isolation jacket and dedicated regulator per isolated section | Power and upkeep items → local game climate | No free climate inheritance through shared walls |
| orchard · HV onward | 7×7×7 plot with boundary markers, harvest port and protected seed or sapling slot | Host-permitted game plots → actual harvested items and recorded lineage | Validate clearance and ownership. Never break neighboring builds |
| comb_routes · tier per recipe | GTIE recipes on qualified processing hosts, D04 planning optional | Identified comb + paid reagent → intermediate → finished output after valid processing | No direct ME conversion or substitute bypass |

### Service, mutation and collection

Keep vanilla pack activities available from the start. Supported GTIE hosts progress from native game chance to infrastructure-assisted game chances and finally explicit technology-gated deterministic GTIE outcomes. Do not patch original machines. Track manual discovery, archive confirmation and editing separately. Family milestones may unlock filters and comparisons. Completionist achievements remain optional. Evaluate hard progression only against explicitly named records.

### Capacity and climate

Proposed physical base 16 slots per section. Paid upgrades allow 32 then 64, with 64 a hard cap for this fixture. Occupancy also requires live energy, IPU and server allowance. Expansion adds sections. Density alone grants no output per colony. Keep physical service before grouped computing. A 1024-slot plan needs 64 base sections or 16 fully upgraded sections, with extra density hardware and compute in the second case. A server cap of 900 must report 124 unavailable slots for either design.

Separate buildings can maintain different climates with ordinary independent controllers. Mixed climates in a shared building require dedicated jackets, regulators and higher upkeep. Compare blocks, floor area, service access, EU/t, IPU and failure isolation. Validate each zone and its actual required flowers independently. If a jacket breaks, stop affected starts, retain inventory and keep unrelated valid rooms running. Ambient conditions alone do not qualify a broken isolated section. D06 compares build alternatives without granting stock.

### Industrial orchard and crops

Use two distinct game adapters for tree and crop hosts. Start with one proven species per host. Scan the authorized plot, read native mature and permitted harvest states, compare desired in-game product, yield and available space, then present legal candidates. Require confirmation before changing the active line. Record actual child item references, attempts and outcomes in separate archive namespaces. Unsupported tags are read-only. Do not infer inheritance from an item name.

Retain at least one protected planting item per active game variety by default. Only replant from available surplus. Require enough output space, an intact plot and verified native permissions. A tree crossing a boundary blocks automatic harvest until resolved. A full chest pauses work. Never duplicate native drops on restart. Synthetic test case: two protected saplings out of three permit one placement. Moving a boundary before harvest cancels the operation. A crop mission can supply a D07 carrier ingredient as an optional alternative after material qualification. Neither orchard nor crops are mandatory for the first D09 comb.

## Candidate species and chains

These are proposed GTIE game identities, not claims about existing Forestry content. Check name collisions, exact product keys and pack progression first. Each entry requires an earned discovery and a permitted host. Optional cross-branch outputs must not unlock their own prerequisites.

| Species key | Unlock evidence | Product → industrial route → use |
|---|---|---|
| catalyst · Catalytic Bee | First verified GTIE hive service and material processing access | Amber comb → separation → catalyst carrier for GTIE finishing |
| thermal · Cryogenic Bee | D03 qualified cooling loop and existing cold material | Frost comb → cooled processing → thermal filler for exchanger parts |
| veil · Veilweaver Bee | D10 collection access, earned native magic discovery and a verified GTIE apiary cycle | Veil comb → powered separation → living filament for ARC-04 |
| light · Photonic Bee | Prior optical component and qualified D07 insulator | Prism comb → optical finishing → lens substrate |
| repair · Regenerative Bee | D05 paid service completion and D07 drive insert | Repair comb → compaction → consumable service pad |
| stellar · Stellar Bee | Actual D11 world access and eligible local material | Star comb → world-qualified processing → local concentrate |
| quantum · Quantum Bee | Original advanced material and relevant D08 project | Phase comb → powered refinement → intermediate for the same gated material |
| genesis · Genesis Bee | Commissioned Genesis Complex | Genesis comb → dedicated late processing → ecosystem component for further projects |

### First living component without a circular dependency

Proposed Veilweaver unlock is a GTIE collection milestone granting access to a paid species acquisition recipe. Require the milestone, an ordinary permitted game input and an already accessible native magical ingredient. Verify all three independently of ichor, D08 living, Genesis and D07 hybrid outputs. A blueprint, a purchased comb or an archive import never grants the milestone.

Fixture: four Veil combs + one ordinary consumable filter + metered EU produce one living filament in a supported separator. This recipe cannot produce ichor. ARC-04 consumes one filament alongside its separately paid authentic ichor precursor and native finishing costs to make one living composite blank. D08 living can consume a qualified sample after its own prerequisites. It grants the joint project dossier. D07 hybrid finishing requires separately paid inputs and inspection. Never spend one physical filament twice. Do not require the dossier for the first blank. Genesis expands programmable production later.

### Rare-resource contract

1. Verify original acquisition through a qualified D08 record or equivalent server receipt from an allowed non-D10 source. A recursive output, preview or unproven held item cannot establish first access.
2. Recheck original research, tier, world-specific conditions and host access per batch. Keep eligibility per exact material identity, including alternate item representations.
3. Debit the specified reagents, combs, power and processing time. Emit only the authorized intermediate. Require a separate industrial finishing operation before a usable material appears.
4. Block missing inputs, direct bypasses, cross-mod recipe shortcuts and positive recycling loops in GTIE registrations. Quarantine conflicting GTIE outputs, preserve original recipes. Unknown adapters stay disabled. Report missing prerequisites to the player.

## First quest sequence

Service one hive → observe the protected-stock stop → approve the first legal pair → record a discovery → confirm an eligible trait → compare two production plans → measure an upgraded section → process the first Veil comb batch. Gate each event independently on actual receipts. The first comb requires only its listed prerequisites, so the later tutorial must accept prior completion. Use EN/RU/DE, stable IDs and single reward issuance. Defer programmable organisms and reactor content to later work.
