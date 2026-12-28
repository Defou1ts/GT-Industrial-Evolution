# Forge integration prealpha.4
Initial integration only. Build configuration based on GTNH ExampleMod1.7.10's settings convention 2.0.20 and Gradle 9.3.1. The original four direct dev dependencies match the [official 2.9.0 manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/master/releases/manifests/2.9.0.json) checked on 2026-12-13. These are GT5-Unofficial 5.09.54.265, GTNHLib 0.11.54, ModularUI2 2.3.94-1.7.10 and StructureLib 1.4.47. D00 S2 pins the fifth dev dependency, Applied-Energistics-2-Unofficial rv3-beta-1095-GTNH, to the installed pack version. The Gradle runtime classpath can differ from the full pack. No automatic publishing.

Registers four items, non-ticking data cable and terminal tiles and the MK I controller. Sneak-right-click a supported GregTech machine as its owner with the configuration tool to view active/idle and stored EU. Missing/invalid readings remain unavailable. See [CONTENT-001b](#content-001b) for sprite sources. The tool also edits owner-scoped cable connections. See CONTENT-001a for the Assembler recipes. The [optional BQ tasks](questbook.md#quest-001a) use a confirmed MK I debit, a fresh cable-connected sensor reading, a recipe observed in the owner’s terminal, an observed cable repair and eight machines reporting simultaneously. The mod never installs quests into a world automatically.

Core CI compiles the pure domain. Forge CI checks formatting, tests and packages the mod. Run the dedicated [smoke test](qa.md) separately. Do not put experimental artifacts into a production world.

## D00 experimental local stock

Use the [Configuration Tool](#content-001a) with up to three samples in other hotbar slots. Sneak-right-click an accessible single vanilla chest. Choose a slot number, enter a target from 1 to 999999 and press Save for each sample. A matching sample updates its existing row. The × button forgets a target. A pending link confirmation takes priority. After cancellation, click again to leave network selection and open stock. No controller, power or ME connection is required.

The header identifies the chest by coordinates and shows when readings go stale. An empty list explains the first save. Select a row to inspect its full name and exact counts. Each row shows the physical count, target and positive shortfall. Brackets identify the first matching hotbar slot. An asterisk marks an exact NBT sample. The next chest uses the same personal goals and its own contents. No items move and no jobs are submitted.

The server accepts only the active tool window, current revision and unchanged sample. It checks edit rights, distance, tile identity and vanilla chest access before reading. Missing neighbors, double chests, obstruction or lost access invalidate the view. The client hides readings after two seconds without a refresh. PlayerPersisted stores version 1 of gtieStock with registry names, damage, optional exact tags up to 4096 bytes each and goals. An unreadable list blocks edits. Existing network and item save formats are unchanged.

## D00 experimental ME planning

Sneak-right-click a powered **ME Drive** with the Configuration Tool. The same three saved goals apply. Use **Edit targets** to change them and **Back** to return to the list. The header identifies the drive. Each refresh reads one grid through its item monitor, including attached storage buses. It never adds a separate chest count. No MK I is required. The chest path does not use an ME grid. GT5 itself requires the AE2 mod in this pack.

The server checks the original tile, node and grid, active channel, power, edit access and AE2 EXTRACT and CRAFT permissions. Access loss closes the view. Every ten ticks a read-only preview shows physical stock, the remaining primary output of standalone CPU jobs, and the net shortage. AE2 [CraftingCPUCluster](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1095-GTNH/src/main/java/appeng/me/cluster/implementations/CraftingCPUCluster.java) decrements the final output as it returns. Intermediate steps, jobs for external requesters and potential byproducts receive no credit. Opening or refreshing the preview never submits an order.

Solid bars show stock, stripes show incoming items up to the target. Numbers show the actual amounts even above the target. Select a row to inspect the batch and full quantities. A missing pattern and the absence of an idle player CPU are separate indicators. The batch preview rounds the net shortage up to a whole number of pattern runs. [Different valid yields](#competing-me-patterns) require calculation. Unknown outputs or suspended deliveries leave the affected values unknown. A question mark never means zero. The preview checks at most 256 active CPUs, 64 patterns per target and 64 outputs per pattern. Larger sets have no corresponding estimate. An idle CPU does not guarantee enough bytes or ingredients.

## D00 experimental ME orders

The right column shows the proposed quantities and explains exclusions. On compact screens, use the separate order view. Add a missing pattern to an ME Interface or free a suitable crafting CPU as indicated. With encoded patterns, ingredients and an idle crafting CPU, press **Calculate**. Check the result before submitting. **Order N items** submits only the ready lines. N counts items after rounding, and each line needs its own compatible player CPU. For example, 116 of 128 plates with a yield of six and no incoming plates means two batches. If wire and circuits lack patterns, only 12 plates go into the order.

**Back** leaves review without submitting. Neither closing the window nor changing a target cancels an existing AE job. Wait for the physical stock to arrive after acceptance. To order again, check the refreshed quantities and calculate a new plan.

The server starts up to three standard AE2 calculations at a time and polls completed futures on the stock refresh. A review expires after 600 ticks. The client sends only a window revision with the action. The server checks the saved list, access, grid storage, pattern snapshot, free CPUs, running jobs and all displayed quantities again. An outdated review cannot submit. The [AE2 crafting cache](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1095-GTNH/src/main/java/appeng/me/cache/CraftingGridCache.java) receives a player source and a specific idle CPU for each approved row. AE2 commits the inputs. A refusal leaves earlier orders in place and requires a new review before retrying.

Back up the entire stopped world together. The server writes an owner-specific order journal in world data. It flushes an intent to a temporary file and atomically replaces the journal before each submission, then records the standalone AE2 job ID. Opening a window never replays the file. A matching active ID means accepted. Physical stock and remaining job output update separately. For each accepted ID, GTIE registers completion and cancellation listeners on its AE2 CPU. The CPU saves these with the job. The v1 journal reads the outcome, ordered quantity and last observed partial return when present. When upgrading, open the original network while an older job is still active so GTIE can match its ID and output. A previously finished job with no recorded event stays at **Check order**, even if the stock count looks right.

A missing reply, conflicting events, a different storage number or consumption before the expected amount is present can also require a check. Restore a consistent backup for damaged data. Do not delete the journal to retry. Update both sides together. Keep the pre-upgrade backup for rollback, including CPU chunks and world data.

### Choosing one ME target

With two shortages and one free crafting CPU, **Calculate** normally assigns it to the first eligible target. To choose a different item, open its row in the list or review and click **This item only**. Check the rounded quantity. **Set aside** means the other goal stays saved and will not be submitted. Confirm with **Order**. To reconsider before ordering, use **Back** and **Calculate all**. Changing the review invalidates the previous confirmation button.

The same choice works after reopening the original ME Drive. The server reads the saved targets again. It does not remember a temporary selection or infer refusals from missing stock. Accepted jobs retain their IDs. An uncertain job stays locked. No sample, target edit or extra CPU is required.

Update both sides together. ME command 7 carries a window revision and one unsigned row index (nine bytes). The server validates the list, selected row and journal before calculation. Only a new confirmation submits. The appended deferred state is temporary. The journal and target format are unchanged. [Checks](qa.md#d00-s3n-one-me-target)

### Recovering a partial ME order

If ME accepts one row and refuses another, keep the stock window open. Check the refused item and its materials. Select **Review refusals** to calculate only those rows. The number on this button is an estimate. Check the new list before pressing **Order** again. Accepted jobs keep running. Closing the window discards the refusal selection. On reopening, check the saved goals and deliveries before calculating.

An active delivery can advance during review if the same receipt and CPU account for every item moving from incoming to held. A withdrawal, mismatched count, changed batch, different active jobs or changed CPU availability still invalidates the review. If a submission has no reliable reply it stays locked. Do not submit it again.

Use matching builds for the new review command (ID 6, eight-byte window revision). The server selects refused rows from the current window. Only a separate confirmation can submit to ME. The journal format is unchanged. [Checks](qa.md#d00-s3m-partial-me-refusal)

### ME receipt limit

Each new job needs a free entry in your journal. The 32 entries cover all your ME networks. With one free entry, only the first eligible job appears in the approval total. **Receipt limit** marks the rest. With no space, no new job can start.

Go back to **Deliveries** on the original network. Check the machine and clear a verified receipt. Only that network's receipts are visible there. An uncertain order stays locked. Calculate again and approve the new total separately. The server checks capacity and the planned items again before submitting the first job. [Limit checks](qa.md#d00-s3l-receipt-limit)

### Shared ME ingredients

**Shared input** shows how much more of each reported ingredient this row needs if you also order all ready rows. GTIE assigns stock and CPUs to complete jobs in target order. It then checks each excluded row against the remaining stock, even if the ready job comes later. For example, with 47 ingots, a ready job using 12 and another needing 48, supply 13 in either order. A blocked job consumes nothing. If several jobs are blocked, each amount covers that row alongside the ready jobs. Do not add these estimates together.

**Total to add** combines the full costs of two or more blocked jobs with the ready jobs and subtracts available stock once. For 32 seeds and 64 melon blocks, 20 slices in storage leave individual gaps of 12 and 556. Both estimates credit those same 20 slices. [Add 588 slices](images/s3k-total.png) to reach 608. Use the arrows for other ingredients. Recalculate after restocking and check the jobs and CPUs before approval.

GTIE omits the combined figure if the costs are incomplete, observations conflict or more than 64 ingredients are missing. An optional ME review extension uses a zero byte before a count of 1–64 and 16 bytes per ingredient, followed by the usual optional delivery list. Match client and server versions. The journal format is unchanged. [Refill checks](qa.md#d00-s3k-combined-me-refill)

You can confirm the ready rows now. After delivery, add the shortage, calculate again and confirm the remaining work. Alternatively, replenish the reported shortage before approval. That invalidates the old review. Calculate again and check the new total before confirming.

For single and combined reviews GTIE reads the physical extraction quantities from standard AE2 V2 plans, separately from requestable outputs. It checks plain items and [exact tagged variants](#exact-me-ingredients) on the current network monitor. As in the single-row shortage display, each plan has a limit of 64 resolved tasks and 64 entries. Fluids, tags above the stock sample limit, wildcard damage and unsupported plans still rely on AE2 at submission. GTIE does not reserve stock on the grid. The server checks the combined requirements again before the first submission and the relevant inputs before each subsequent one. Update both sides together so a client can read multiple ingredients and a blocked row before the ready one. [S3g checks](qa.md#d00-s3g-shared-me-ingredients) · [S3i checks](qa.md#d00-s3i-shared-stock-in-simulated-jobs)

### Competing ME patterns

If several patterns make different quantities of the same exact item, the list shows the shortage. Press **Calculate** to let ME choose. For four plates in storage, a goal of nine and patterns for two and four, the request starts at five. Check the whole output and the extra plates before confirming. The available patterns and AE's choice determine the surplus. GTIE does not optimize it.

With AE2 rv3-beta-1095-GTNH, the job output records the request. GTIE checks which pattern tasks fulfilled the [original request](https://github.com/GTNewHorizons/Applied-Energistics-2-Unofficial/blob/rv3-beta-1095-GTNH/src/main/java/appeng/crafting/v2/CraftingRequest.java) and sums their exact outputs across all runs. A step that checks for other resolvers adds nothing. If production exceeds the gap, the server requests one more calculation for the full quantity. Approval requires a stable whole output, at most 999,999 items, and a complete item budget. An uncertain result, including the same item as an intermediate output, stays excluded. A change to the alternatives or their priorities invalidates the review. Only confirmation can submit a job. Its CPU request and journal entry both use the displayed quantity.

Match builds. The ME snapshot uses batch −2 for alternatives and appends a four-byte quantity after the hotbar mask only for ready rows with that value. Unknown stays −1. Existing saves, commands and receipts are unchanged. [S3s checks](qa.md#d00-s3s-competing-me-patterns)

### Linked ME goals

If two short goals have patterns and one job needs stock of the other's output, the same confirmation could change the quantity or the starting balance of a delivery. The review now offers the first eligible job in saved order. **Linked goals** marks the later row. To reverse the order, open that row and choose **This item only**. Confirm the chosen job, wait for delivery and calculate again. Approve the new quantity separately.

GTIE checks both directions of the dependency using the physical extractions of standard AE2 V2 item plans. A skipped row consumes no ingredient, CPU or journal slot. Other independent jobs can still join the approval. Sharing an input alone remains subject to the [combined stock check](#shared-me-ingredients). The extra review state is appended to the wire enum. Match builds. No changes to saved targets, receipts or recipes. [S3r checks](qa.md#d00-s3r-linked-me-goals)

### Spending covered ME stock

When another job draws on a goal already covered by stored or incoming items, review the negative quantity alongside **Top up** or **Goal still met**. Open the ingredient row to see the draw, the stock that will remain and the shortfall after deliveries. Only the positive ready quantities enter the approval total. Confirm to spend the stock, or add the exact ingredient and recalculate before approving. GTIE neither reserves it nor orders replacements. A change to the saved ingredient balance invalidates the review even when all jobs still fit.

The server sums physical extractions for admitted jobs using [exact variants](#exact-me-ingredients). A blocked job or another variant adds nothing. Only a complete budget produces a projection. Count incoming stock once towards coverage, never as an input. Live balances, the three saved goals and the receipt format stay unchanged. Match client and server builds. An optional ME review suffix before refill and receipts uses marker `0xff` followed by one signed 64-bit quantity per goal in display order (25 bytes maximum). No further item tags cross the wire. [S3q checks](qa.md#d00-s3q-spending-a-covered-me-goal)

### Exact ME ingredients

When a standard V2 plan extracts a tagged stack, two jobs that need the same variant now share its balance. Other tags and plain stacks have separate balances. Calculate, check **Shared input**, then confirm the ready job or open the other row and choose **This item only**. Withdrawing a required stack before confirmation invalidates the review. Recalculate after supplying a reported shortage or when a previously sufficient ingredient runs short in a blocked job. Removing surplus above the required quantities leaves the review valid if nothing else changes. Only a new approval can start work.

The quantity next to **NBT** is for the exact variant in the pattern. A number in brackets points to the first matching hotbar sample. An asterisk means no matching sample is on the hotbar. Use the pattern to tell variants apart if several rows have the same base name. The sample stays in your inventory. The server sends neither custom names nor tag contents in the shortage report.

Use matching builds. An ingredient still occupies 16 bytes. The high half of the former damage field carries 0 for plain items, 1–9 for matching slots or 10 for a tagged item with no match. The lower half holds damage below the wildcard value. The stock sample limit of 4,096 serialized tag bytes applies. No change to saved targets or receipts. [S3o checks](qa.md#d00-s3o-tagged-me-ingredients)

### Sizing an ME crafting job

**Low memory** compares available bytes with the job size reported by AE2. Open the row for both numbers. The largest compatible idle player CPU still available for that row must fit the whole job. Two separate 1k CPUs cannot run one 1,200-byte order. Add enough storage to one cluster or bring another suitable CPU online. **CPU assigned** means another ready row already has the suitable CPU in this review. **CPU mismatch** means no idle player CPU supports the job.

GTIE chooses the smallest adequate CPU in target order. A capacity change invalidates the calculation even if the cluster identity stays the same. **Quote expired** also requires a new calculation. If nothing is ready, use **Calculate** directly in review once an eligible CPU is available. Confirm the new total separately. The server sends two additional longs only for a memory shortage. Update client and server together. Existing saves and recipes stay unchanged. [S3f checks](qa.md#d00-s3f-crafting-cpu-capacity)

### Finding a missing ingredient

If a standard AE2 calculation can only simulate an order, **Input short** shows the known ingredients to add. The first two icons and quantities appear together when they fit. A plus sign counts further ingredients. Open the row for names, exact amounts and arrows to page through the list two items at a time. Long counts stay intact in the details. [S3j checks](qa.md#d00-s3j-several-missing-ingredients)

With two plates held, four wanted and a one-to-one pattern, a single ingot in ME leaves one ingot missing. The icon identifies the ingredient even when the output has the same translated name. You can order a ready job alone. To include both, supply the missing ingot first. If the ready job also uses ingots, follow [Shared input](#shared-me-ingredients) for the combined shortfall. A change to the reported stock invalidates the partial review. Press **Calculate** on the same screen and confirm the new total separately. The server checks the quantity at refresh and on approval, including changes while AE2 was calculating. Withdrawing required stock from a single ready job also invalidates approval. These checks cover the same plain and tagged items as the combined review. [S3h checks](qa.md#d00-s3h-replenishing-a-mixed-review)

The server compares the simulated plan with AE2's starting inventory using a simulated extraction. Inspection is limited to 64 resolved tasks and 64 plan entries. Larger plans use the generic reason. It skips fluids, unregistered items, wildcard damage and oversized tags. Without a reliable item the generic reason remains. A single shortage adds 16 bytes to that row in the server response. Multiple shortages add one count byte and 16 bytes per item. No new client commands. Match both builds. [S3e checks](qa.md#d00-s3e-missing-me-ingredient)

### Following orders after removing a target

After confirming an order you can remove its target and use all three slots for other items. Sneak-right-click a powered **ME Drive** on the original storage network with the **Configuration Tool**. Choose **Deliveries** and use the arrows for additional entries. The button shows receipts outside the target list. For listed targets it also shows cancellations, active orders with a recorded lot size and completed lots below the expected stock. You need the usual access rights and no sample.

For a new order, **Returned for this job** tracks the exact CPU job. For example, if 86 plates were already in ME and you ordered 42, the counter starts at 0 / 42. After six return, it reads 6 / 42. Moving plates out of storage changes the physical count without undoing that progress. An older receipt with no recorded lot size has no counter. A question mark means the CPU could not confirm a reliable count.

On cancellation **Last CPU report before cancel** shows the last partial return observed while the stock window was open. More items may have arrived between observations. If no partial return was seen, the count is unknown. [Partial return and restart checks](qa.md#d00-s3c-partial-returns)

Compare expected stock at submission with physical stock and incoming output across the network. When the CPU is idle for this order and no matching output is pending, check the result.

- **Job complete, stock in ME** requires a completion event for this order and at least the expected stock. A listed target reconciles automatically on refresh.
- **Done, stock lower** means the CPU confirmed the exact lot and the current stock is below the original threshold. For example, a pipe may have taken one of two plates. Check **Returned for this job**, **Expected stock** and **Held**. The stock difference alone cannot tell you where the items went. If the original lot size or completion proof is missing, the lower count keeps the order locked.
- **Job cancelled** remains visible even if someone supplies the same item. Check the processing machine for inputs or unfinished work before ordering again.

**Clear receipt** rechecks the displayed result and removes only that entry. Items stay in place. Clearing cannot submit or cancel an order. To replenish a listed target, go **Back**, **Calculate**, review the new gap and confirm. Normal batch rounding still applies. [Withdrawal before review](qa.md#d00-s3d-stock-used-before-review) · [Checks for removed targets](qa.md#d00-s3a-orders-outside-the-target-list) · [Cancellation and restart](qa.md#d00-s3b-job-outcomes)

## D00 experimental apiary collection

Craft the **Apiary Service Cover (MV)** in an MV Assembler with an MV Conveyor Module, MV Sensor, one GTIE Control Processor, two aluminium plates and selector 13. The selector stays in the machine. The recipe costs 120 EU/t for 200 ticks and requires Forestry to be installed.

Fit the cover to a horizontal side of your own single-slot MV Battery Buffer. Place your Forestry Apiary against the cover and an accessible single vanilla chest one more block along the same line. Keep all three in one chunk, enable Forestry pipe access and stay within eight blocks of all three. Charge the buffer. A service check every 20 ticks moves at most one whole compatible stack for 128 EU. Make space in a single slot to restart collection after a full chest warning.

The cover records the installing owner's UUID in GT cover data. Missing or unknown data disables transfer. Both owners, edit rights, range, pipe access and loaded tiles are checked again on each pass. Only native Forestry 4.11.40 Apiary product slots 2 through 8 are candidates. Native bees in those slots are excluded. Frames and breeding slots never enter the transfer. There is no pairing or cycle restart in B1.

## D00 experimental apiary restart

B2 reuses the [MV service line](#d00-experimental-apiary-collection). The Configuration Tool takes one LV circuit, one LV Sensor, one GTIE Data Transceiver and two steel plates in an LV Assembler with selector 12. Leave the selector in the machine. No controller or ME access is needed.

1. Put a spare princess in hotbar slot 1 and a drone with the same Forestry genome in slot 2. To protect more princesses, put additional matching spares on the hotbar before enabling repeat. For example, two matching princesses set a minimum of two. The samples stay in your inventory.
2. Hold the tool in another slot. Sneak-right-click the edge of a visible battery buffer face nearest the Apiary. The message confirms the protected count. You may move the spares into your main inventory. Keep at least that many there or on the hotbar and stay within eight blocks of the line.
3. Leave both breeding slots free. The cover collects products first. On an idle pass it returns one matching princess and one matching drone from the Apiary's own outputs for 128 EU total. It never draws from your inventory or from the chest. Forestry handles mating, conditions, production and offspring. Inspect the housing for a queen error and clear excess drones if outputs fill up.
4. To stop, hold the tool in slot 1 and repeat the edge click. Stop before changing samples or lowering the reserve. Collection continues. Logging out, losing access, leaving range or reloading the housing cancels repeat. Re-enable it after returning.

The server checks the exact native tile, owner, edit and pipe access for the line. The sample must round-trip through Forestry 4.11.40. Only the generation counter and analysis flag are ignored for matching. The actual stacks retain their tags. A missing reserve, unmatched offspring, occupied input, full product destination or insufficient power blocks restart. Four native slot writes and the final GT debit occur in one server call. A refused debit restores the original slots. Nothing is queued across saves. The existing v1 cover format stays unchanged.

The reserve covers this local service only. Keep spare princesses in the owner's inventory, outside automated extraction. No team-wide custody, pair optimization or guarantees for an independently operated hive.

## D00 experimental local survey

A1 uses the [Configuration Tool](#d00-experimental-apiary-restart) alone. No controller, channel, network binding or power is needed for a scan. An LV Assembler makes two Data Transceivers from an LV circuit, four fine copper wires and a steel plate in 100 ticks at 30 EU/t.

1. Sneak-right-click in the air. This clears previous tool selections and pending link confirmations. Repeat in the air to cancel.
2. Release sneak. Right-click two opposite corner blocks in the same dimension with the tool in the same slot. Walk between them if needed. Both corners count. Choose up to 32 blocks on X and Z, 16 on Y and 8,192 positions total within a minute.
3. The snapshot shows its size and minimum X/Y/Z. Green marks an owned active GT machine, even behind a wall. Blue marks inactive GT tiles, amber marks owned GTIE cables and terminals. Grey shows ordinary blocks. Purple means unsupported, red means private, white means unloaded. These last three categories have no usable machine data.
4. Turn by 15 degrees with the arrows. Lower or restore the top layer with minus and plus. Counts follow the visible layers. Close and rescan for a newer reading.

The server validates the real tool interactions and both corners again at tick end. It checks loaded state, mining access and edit rights on all faces before looking in the existing chunk tile map. GT machine state requires a matching owner and live host. Only dimensions, origin and cell categories including qualified service and output directions travel to the viewer. The client can rotate or slice without sending positions back. The page is transient. It cannot submit jobs, spend EU, place blocks or resume a link edit. The scan does not infer a machine's process from its inventory, and support for third-party claims is still unqualified.

## D00 experimental platform draft

A2 adds a ghost cobblestone platform to the [local survey](#d00-experimental-local-survey). Include the floor and two layers above it. Open **Platform**. The first three pairs of buttons move the corner in X, Y and Z relative to the survey minimum. The last two change width and depth. The coordinates under the view give the absolute corner. Moving or resizing restores all layers. Turn and cut controls still work. The quote always covers the whole draft.

- Cyan diamonds mark empty floor positions. **Cobble +N** counts known additions. Existing plain cobblestone needs no replacement. No excavation credit or inventory withdrawal.
- Red marks a known floor collision. Amber marks a column with less than two clear blocks above the proposed floor. White flags unknown space, including space outside the survey, private positions or unsupported tiles. Counts can overlap. A red mark takes precedence over amber, then white. A draft with any warning is unresolved.
- **Save** stores geometry in one personal slot. **Replace** overwrites that slot explicitly, including a draft outside this view. To reopen, rescan a region containing the whole footprint at its elevation and open **Platform**. The quote uses the new snapshot. A smaller region starts a fresh preview without replacing the stored one.

The client sends five bounded relative dimensions, the finish and template codes and a window revision on save. The server verifies the open tool, operator, corners, surveyed columns and previous slot before writing. Rejection requires a new scan. The optional player tag `PlayerPersisted.gtiePlatform` v1 holds seven integers (version, dimension, X, Y, Z, width, depth). Unknown formats stay untouched. This is a layout preview. It neither validates structural support nor places blocks, orders materials or changes an active line.

## Industrial Architect workshop preview

- [AX-01/02](architect-9x9.md) uses the first corner of the first map opened in the session until a save pins E5. The private optional `PlayerPersisted.gtieCampus` v1 stores name and coverage. The header has version, dimension, west, north and revision. Each sorted nonempty entry stores Y × 81 + sector and eight mask words in local Z/X order. Limit 256 entries. A bit records only historical coverage. It cannot authorize a read or contribute a block to a quote. The optional floors byte array holds a count and up to eight (Y, height, name) entries of at most 27 bytes each. The server validates unique names, non-overlap, build heights and retention of previous slots before replacing both lists under one revision. Floors are design intent only. No changes to the platform, versions, reservations or Survey codecs.
- A survey window serves the owner one map on demand (at most 10,241 payload bytes) and accepts one save with a window ticket, name and floor list (12–1,005 bytes). The server chooses all positions. Rechecks use up to four of the existing eight 256-position slices per tick, with one per running check. Lost access, changed observations except idle/active on the same machine code, stale revision, invalid records, dimension mismatch and overflow prevent replacement. Only the current page can supersede its own footprint. Unseen sectors require no world reads.
- [AX-03–05](demo-ru.md#завод-в-3d) uses the floor count's low four bits. Bit 7 adds one nonzero wing mask byte before the floor records (NW to SE, skipping the atrium). Bit 6 adds two bytes after any mask, the main control room pose (0–23) and copy pose + 1 (zero means absent). Each pose groups center, west and east offsets in bands of eight, four rotations and a mirror bit. The all-default encoding omits all extensions. Existing maps retain their original bytes until edited. Update both sides together.
- [AX-05/06](demo-ru.md#правка-мастерской) reserves bit 5 for up to 24 modified areas after the optional post and before floor names. A one-byte count precedes sorted unique records. Each has a two-byte index (36 × floor slot + 4 × district + quadrant), a count byte with the original subdivision in bit 7 and up to four rooms. Seven bytes per room store relative X, Z, width, depth, pose, door and finish. The finish uses two bits each for walls and lighting, one each for glazing and planting. The extension adds at most 745 bytes (965 total for floors before district styles). No individual blocks travel with it.
- [AX-04f/10a](demo-ru.md#стиль-крыла) uses bit 4 of the floor header for three bytes immediately before the wing mask. Big-endian unsigned medium, three bits per outer district starting with NW in the least significant bits. Codes 0 to 4 select D, A, B, C and O. Codes 5 to 7, redundant zero and truncation are invalid. Old maps default to D and retain their bytes. With district styles alone the floor list fits 968 bytes. Update both ends together. The existing subdivision bit per district is the deterministic seed. Edited parcels override generation. Their explicit doors replace generated approaches. The server includes style differences in the protected district mask before accepting a revision. No new reads outside the survey.
- [AX-04g/06p/10b](demo-ru.md#стиль-завода) optionally prefixes that record with one tag, an eight-bit override mask in the same district order and, only for painted wings, an unsigned big-endian short with two finish bits per wing. Tags F9–FD select D/A/B/C/O without paint and E9–ED with paint. These counts were invalid in the prior format. A set mask bit with style zero keeps D under another base. Old nonzero styles remain explicit. Unchanged legacy records round-trip without a prefix. Reject contradictory masks, redundant prefixes, zero paint words, missing floors and nested tags. Maximum floor record 972 bytes. Use matching builds on both sides and back up before migration.
- Compare three workshop bands locally from the same snapshot, loading the chosen stack and eye view on demand. Original parcel edits take precedence over generated geometry and paint. Changing the base holds protected districts at their previous style. Changing paint skips those districts. The server compares effective styles, finishes and subdivisions against the original protection mask before rechecking the page. Decorative roof strips are clipped by that mask. These previews never establish clearance, verified materials or a projection.
- Candidate generation uses one level of one 48 × 48 district and the current snapshot mask. Each side-by-side plan has at most four parcels of four rooms plus four approaches each and three street sections. Detailed boxes are lazy. The selected eye view reuses GalleryRenderer at 392 × 308 and refreshes on camera or candidate changes. Area is gross room footprint. Access counts and lengths describe sketched two-wide lanes only.
- A nonzero door pins the footprint and reserves a two-wide straight path to the avenue. The server derives the path from the wall offset and quadrant. AX-07 ranks at most 38 door positions on a pin action by path length, then proximity to the wall center. Switching avenues restricts the search to the other wall. These choices use the open snapshot and reserves only. It checks room bounds, pairwise intersections, protected columns and reservations on both sides of changes. Changing the wing preserves manually edited areas. Unlock before changing a room or moving its floor. These locks organize the owner's sketch and grant no world permissions. Coverage alone never certifies a path.
- [AX-06/07](demo-ru.md#южный-вход-и-лестницы) uses bit 6 of the area count byte for window overrides in main-floor bays 30 and 31. Bits 3–6 of each room pose toggle the room glazing default for four street sections from north to south. Bit 7 is invalid. The flag must match the presence of at least one override. No new bytes. Older records round-trip unchanged. Use matching endpoints.
- The south approach samples 60 rows × 3 columns × 2 head cells on demand. A street pin ranks openings on that wall and checks the crossing to the inside threshold. Entry checks both the avenue and the crossing again against the open page. The two stair previews use at most 61 sections each, two blocks across, to the nearest higher floor. Protected columns, reservations and known obstructions interrupt travel. Missing observations stay marked even when the preview proceeds. These local views issue no requests.
- [Observation gallery](demo-ru.md#смотровая-галерея) samples two routes on demand. Each step checks a 2 × 2 footprint and two cells of headroom against the current survey, reserved sites and protected columns. The first obstruction clamps every jump. Unknown headroom stays explicit. The western threshold uses slot 0 of area `36 × level + 15`. Interior choices and pins reuse the existing room finish and access record. Applying the draft and saving the project are separate actions. The alternative path, perspective camera and decorative geometry are client previews. The 392 × 308 depth buffer is redrawn only after a change of viewpoint or scene.
- [Service access](demo-ru.md#сервисный-проход) uses the two side landings before E6. The service route reverses the selected stair to its lower landing and enters a marked hatch. A breadth-first search checks at most 47² possible two-wide positions in D4–F6 per pass. It prefers observed headroom and allows a second, explicitly provisional pass beyond the page. Known obstruction, machine margins, room envelopes, the atrium, stairs, risers and reserved zones constrain the path. The last cell at the face is checked separately for two blocks of headroom. Vertical exits are unsupported. No floor support or utility connectivity is inferred.
- [Street service access](demo-ru.md#от-двери-до-станка) starts on the first named floor in a south workshop. Both hatches share one clearance cache of at most 47 × 95 two-wide positions across the south and centre districts. Each hatch uses at most two passes over 47 × 59 door positions and two over 47² shop positions. Stop at 192 positions per route. Use the opening, avoid other rooms and ponds, keep the arch clear and prefer observed headroom. The two paths and cursors live only in the view. Changing the machine or face replaces the pair. Gap groups consecutive missing samples on request, carries the previous 2×2 footprint across each cut and uses Survey's existing bounds for floor plus two headroom layers. A rectangle is advice for the next manual scan. It grants no access or coverage.
- AX-10b previews the main level from E6 to the foundry using the same two CampusWalk routes as the gallery. Direct and detour each keep just distance, unknown pad count and the first stop and sector per candidate. Obstructions suppress the distance. Previewing a door does not pin it.
- AX-10a computes the selected storey of a single district or the main level of the campus on demand. Each preview keeps counters only. A temporary 144×144 bit plane assigns each position to workshop floors first and then marked ways, walks and approaches. Only the current local Survey can distinguish paving or soil, air and obstructions at floor Y. Excluded parts never enter the counts. These figures cannot authorize a bill or a guide.
- [AX-09ca–cb](demo-ru.md#четыре-зала-и-галерея) reuse the linked stair and gallery protocol. Values 144–179 in the unsigned partner byte encode two ordered opposite slots and one further slot on the starting bank (4 × 3 × 3). The first slot still comes from the authorized approach. HALL_FOUR is appended at ordinal 22 and adds mask bit 8. The server resolves all four actual pins, checks both crossings against the same layout and reuses the capped street, floor and shell scans. The 11-word wall and 15-word stage records keep their original lengths. The storey shortcut transfers the chosen doors and shaft side into a new street request. It never imports a price or grants permission to project.
- [AX-09cd–cf](demo-ru.md#кабель-в-смете-четырёх-залов) add POWER and SHOW_POWER_A/B to the four-hall gallery. A 35-byte request prefixes LINK or SHOW_LINK with two survey indices and three bits for shaft, hatch bend and supply bend. The server resolves the endpoints again on a separate service cursor. The stair choice stays independent. After both lower passes and the upper inspection, one further grant covers up to 256 distinct cable, spare and endpoint reads. A route intersecting a planned pad, walking clearance or upper check is reserved. The reply prefixes the linked report with a length and 8–72 bytes of shaft bills. Only the chosen branch adds cost.
- [AX-09cg–ci](qa.md#d06-workshop-resume) add PIN_POWER_A/B. The 39-byte request prefixes SHOW_POWER_A/B with a sector, phase and unsigned short return index. Recheck the ticket, owner, project, reservations, both lower passes, upper path and chosen cable masks against the previous quote. Require a gap in scope and a valid pad. Success returns the 100-byte address and new bills. Failure grants no projection. The optional lastPowerV1 in the owner's campus record consists of a 12-word route, 11-word wall and two filter indices. It travels under bit 64 before the other atlas hints. Old records omit it. A new project revision drops hints. Resume reconstructs the geometry and requests POWER again. Only the separate guide button requests SHOW_POWER_A/B. Seam inspection uses the reviewed path locally, keeps both sides in the stability check and never charges the neighboring endpoint to the selected sector.
- A guide requires the same session, ticket, revision, reservations, reviewed serial, layout choices, walking observations and selected connection masks. Only a successful recheck can refresh the existing route address. A/B switching uses the reviewed pair. Changing the supply bend requests a fresh pair. Sector and phase limit the display, with the full run and spare still monitored. The old building and gallery addresses and saved formats remain separate. Update both endpoints together.
- AX-09cc uses the same LOWER_STOP reply for an authorized linked projection or bookmark request whose matching lower bill now encounters a readable obstruction. The three bytes after the serial identify the stop in the current layout. The server clears the reviewed request and returns no usable bill. A gap, changed permission or stale revision cannot reveal a position. Update client and server together.
- [AX-09by–bz](demo-ru.md#две-пары-залов) use the existing room editor and revision checks. A split writes two ordinary rooms in the original bay. A four-room selection uses marker 254 plus an unsigned short for the opposite slots, second origin slot and page. Legacy selections still take one byte. The lastBuildV1 array still holds 15 integers. An extended build prefix is 53 bytes. Both sides need matching versions. A combined price carries five additional unsigned shorts for the extra missing materials. The first crossing and its rooms own the prefix of the ordered position map. The second crossing only adds new positions, with incompatible roles rejected. Two passes check one stage per tick with the same 1,024 sample cap including services. Denials withhold totals. No material credits are saved.
- [AX-09bw–bx](demo-ru.md#закладка-этапа) keep the legacy 44-byte lastJointV1 and add an optional lastLinkV1 int array to the same player record. The atlas flag 32 prefixes 15 words before any other cards. They encode the grouped course address, phase and target XYZ. No bill, observations or authority persist. Requests 55 (save against the reviewed serial) and 56 (resume with no prior) add two unsigned short indices after the mask, 34 bytes total. Resolve both against server geometry and check both bills on save. Resume compares the personal address and samples again. A blocked lower review may return 57 with serial and a three-byte stop. It grants no price, pin or projection. Unknown or protected cells never produce this locator. Use matching client and server.
- [AX-09bs–bv](demo-ru.md#от-залов-до-галереи) use actions 53 and 54 for a group plus the complete stair and gallery. Both 30-byte requests prefix the through route with the entrance address, active hall, course and mask. Require at least two shells and the whole-route flag. Projection binds the prior serial, plan revision, reservations, group and exact active course. No new save fields or changes to the 44-byte bookmark.
- After both passes over the halls, grant one separate tick for the flight and upper walk, at most 1,023 cells plus the live anchor. Reject cross-section collisions and require identical surfaces and clear headroom at all 20 landing tiles. The flight owns them and the four upper overlaps. A successful reply carries the serial, stair observations and existing packed group bill, at most 3,579 bytes. Build the combined material list only when the stair has no faults. Reject changed observations in either section before projection. The client checks one page per tick at most, keeping non-landing companions fixed while allowing reviewed stair and gallery gaps to fill.
- [AX-09bo–br](demo-ru.md#смета-нескольких-залов) use actions 50–52 for a group. Quote, show and pin take 30, 31 and 33 bytes. After the course, a mask selects two or three shells in door order. Require the active door and reject aliases for a single hall. An unchanged selection can switch active hall, course or phase locally. The server checks the exact set again before show or pin. One shared position index rejects overlaps. Each hall starts its own bands. Two passes take at most 28 grants of up to 1,024 reads each including the machine. A clear reply before the serial is bounded by 1 + 341 + ceil((800 + 3 × 2,680) / 4) = 2,552 bytes. The overlay checks at most one page per tick across the entire bill. Only the chosen course and sector accept matching placements. The 11-word lastJointV1 address uses bits 24–26 of word eight for the group, zero for all earlier addresses. Rebuild with current pins and permissions. No stored quote, resource operation or world edit.
- [AX-09bj–bn](demo-ru.md#стены-и-крыша-зала) adds actions 47–49 for a connected hall and a one-based course (quote 29, show 30, save 32 bytes). A quote checks all courses of one hall. A local course switch reuses it. Another hall needs a fresh quote. Show and save require a matching prior request, a sector and a full recheck. The server repeats the floor, wall bands and walk with E6, rights, revision and site checks. A wall grant reads at most 8 × 76 wall cells, 18 × 18 roof cells, 76 contacts below and one anchor. Clear data stays within 1,212 bytes before the serial. Two bits per wall cell encode air or the exact design material, never earth. Word eight of lastJointV1 stores 1 + course in its high half for walls, 1 still means paving. The highest wall course owns the roof perimeter. Reopening reconstructs the geometry and validates the saved position. The nearby overlay checks one page per tick and can find a reviewed surface below. No resource or world writes.
- [AX-09be–bi](demo-ru.md#полы-залов-и-путь) adds actions 44–46 to quote, show or bookmark paving (27, 29, 31 bytes). Show and save require a sector and the prior paving approval. The server rebuilds from the pinned doors. It checks at most 800 room floor positions and 341 walk columns on separate grants, repeating both pages and checking authorization, revision, reservations and the machine anchor on each. Shared thresholds must agree. A clear reply adds two bits per room-only pad to the original walk samples, at most 542 bytes including state before the four-byte serial. The manual overlay alternates walk and room checks on separate ticks. Only the walk checks headroom. The existing 11-word personal bookmark uses bit 16 in word eight for a paving filter and door byte. It replaces the stair shortcut and keeps the route and build shortcuts. A fresh request must succeed before guidance. No order, stock or world edits.
- [AX-09ba–bd](demo-ru.md#улица-и-переход) use bit 7 of the existing street partner byte for the crossing between two or three pinned entrances on opposite sides. Resolve the same canonical west/east pads on the server. The crossing owns the paving at the overlap. The chosen street finish applies elsewhere. Credit existing walkable flooring under the street rules. A landing conflict, protected lane, invalid gate or more than 341 distinct columns refuses the combined design. Actions 38–43 keep their lengths. Show filters 9–13 select the link alone, overlap, street alone, full crossing or full street. Filters 0 and 4 still cover the union and the approach before the landing. A plain street approval cannot authorize a crossing. Each page needs its own current check. The 11-word stair return address retains the tagged partner. No bill, read permission or camera state is persisted.
- [AX-09ax–az](demo-ru.md#улица-на-три-зала) extend actions 38–43 without growing the 27–29 byte requests. Partner keys 0…7 retain the second door. Bit 6 tags two ordered three-bit keys, second then third. Reject duplicates, reserved values, extra bytes and triple-only filters on pairs. The server resolves each pin on the same authorized layout and rechecks the full street even for a single sector. Any pad used by two or three walks belongs to the shared group. A two-hall stage excludes the deferred branch and the 20-tile landing. Keep the 341-column limit and split the stair review at the checked landing when needed. The 11-word bookmark keeps earlier scopes and uses the same tagged key in the existing scope calculation. A saved point never grants access or carries an approved bill.
- [AX-09au–aw](demo-ru.md#два-зала-и-одна-лестница) add passage actions 38–43. A 27–29 byte request names a second pin by bay and slot. Street projection also names a branch. The server derives both walks from the same authorized page, resolves identical floor targets once and rejects conflicting landing roles. Projection rechecks the entire street pair even for one branch. At most 341 columns with two head cells each and one live anchor fit in 1,024 reads. When the first gallery sector would overflow the joined review, the street bill can end before the 20 lower landing tiles. The stair review then owns those 20 and the four upper tiles. Each page has independent approval. In word 8 of the 11-int return address, scopes 0–3 keep their previous meaning. A paired scope is 4 + twice the second pin key, plus one for the short gallery. A fresh owner check resolves the point after restart. No approval survives.
- [AX-09ar–at](demo-ru.md#стройка-от-двери-до-двери) add passage requests 30–37 for a street, a joined walk and a gallery continuation. The 26–28 byte requests name a pinned door, level, destination, side and finish. They carry no world positions. Both ends resolve the same path. Server checks the open survey, grant, owner, revision, site reservations, watched cells, headroom and live anchor. A prior review must match scope and fresh observations. The two-wide street ends at the lower landing. Its 20 shared floor blocks and four upstairs retain the stricter flight rules. Limit each pass to 1,024 reads including the optional anchor. A longer route offers the street, flight and first upper sector together, then the upper remainder separately. The second pass checks the upper seam again and skips its cost and targets. The 11-word optional joint address retains scopes 0/1 and adds 2 for door to door and 3 for the first part. It never grants a quote or access. Keep client and server on the same revision.
- [AX-09ao–aq](demo-ru.md#закладка-стыка) keep a single optional 11-int `lastJointV1` in the owner's current campus record. It identifies revision, bay, slot, upper floor, door, core, finish, local or whole scope and world XYZ. A new revision drops it. Open replies 3/7/8 add flag 16 and a 44-byte prefix only when present. Passage actions 28 and 29 add an unsigned short index to the 26-byte joint request. The server reconstructs the route and exact target. Saving requires the same positive prior, matching observations and a current action. Resuming requires a matching stored address and a fresh review. Neither grants a marker. A separate recheck still covers all positions when the client filters the bill and H cycle by height or sector. Filters last only for that review. The cable and wall hints remain independent.
- [AX-07m–n and AX-09am–an](demo-ru.md#стык-лестницы-и-галереи) use passage actions 25 (quote) and 26 (recheck), both 26 bytes. Bit 3 of the destination byte selects the whole deck. The high nibble selects the finish. The server binds the positive prior serial to the same room, plan revision, reservations, door, upper level, side, finish and scope. It revalidates the source page and chunk tracking, then reconstructs the switchback and gallery in one budgeted pass of at most 1,023 distinct samples plus an optional GT anchor. The local scope stops at the first sector boundary. An oversized whole request has no partial result. Action 27 returns a four-byte serial and one surface code per merged position, or just the serial on refusal. Unknown, private, unsupported and machine positions suppress the whole report. Exact observations must match before a temporary marker can open. The client builds a small cutaway from this report on demand. The camera sits 5.5 blocks back with an eye height of 1.62 above the target plane. Changing the heading or focus invalidates the cached image. No new NBT, order, placement or inventory call.
- [AX-07l and AX-09aj–al](demo-ru.md#настил-верхней-галереи) reuse the passage channel. Action 22 requests a 26-byte upper deck review. Action 23 adds a signed sector byte (−1 for all, 0–80 on this walk) and requires the previous ticket, same project, revision, door, side, reservations, finish and floor samples. Both rebuild the walk on the server and check the full strip even for a single sector. The destination byte carries the finish code in its high nibble. After page validation the granted tick samples at most 340 columns × 3 plus one GT anchor. Reply 24 carries a serial, state and either a bounded floor mask or a stop index, at most 345 payload bytes. Update both ends together. No new saved data. The client samples only loaded columns every five ticks for at most 1,200 ticks, drawing within 24 blocks. The edge filter uses four neighbors in that strip. Local progress cannot authorize a new projection or update a bill.
- [AX-07i–k](demo-ru.md#от-улицы-до-двери) uses passage action 20 with a one-byte prefix on the 25-byte ascent request. Bits 0–1 identify the north foundry door, west foundry door or greenhouse (0–2). Bit 2 requests the walking surface instead of headroom. Other values are rejected. The server rebuilds both paths from the saved street door and joins each at the matching upper turn before either hatch. The preferred core and direction are the two ascent flags. No client geometry or block state. After the usual authorization, page and reservation checks, the two paths share at most 1,024 distinct live samples in one granted tick. An incomplete alternate carries no reading. Action 21 returns the serial and up to two results, at most 28 bytes total. Each result is absent, a terminal step, or the first stopping step with its checked world cell. Switching the destination or check discards old readings. A floor match tests only the supported surface palette and upright stair orientation. Neither result authorizes a projection, counts materials, changes a save or proves structural support.
- [AX-07g/h](demo-ru.md#с-улицы-на-галерею) uses passage action 19 for a street door to the next named gallery. The 25-byte request reuses the target short for the upper floor index and two flag bits for the stair core and travel direction. No coordinates, source, projection or prior obstruction are accepted. After the shared page check, reconstruct the pinned approach, steps and landing server-side. Require a surveyed stride or a matching GT identity in E6. A blocked final span to E6 ends the route at the upper D6/F6 bridge. A blocked staircase still stops the walk. Count at most 1,024 samples, skipping shared headroom only between consecutive pads at the same height. A 6- or 15-byte reply describes clearance only. No write to the plan, guide or world.
- [AX-07e/f](demo-ru.md#проверка-просвета) adds an explicit 25-byte request per alternative. Only a saved project with a matching window ticket, revision, room, local pad or surveyed GT target and current reservations qualifies. The server rebuilds the path from its own page. Require chunk tracking, loaded state and all-side edit rights. Revalidate the page in shared 256-cell slices. Reserve four slices for the final tick. Adjacent pads share two columns, so 192 positions need at most 772 samples, plus the GT identity, two face cells and one prior obstruction. Return 6 bytes or 15 with the first stop. A detour references the previous direct result for the same choice. Never accept a coordinate from the client. Missing, private and unsupported samples stop verification. No persistence, auto-building or new resource actions.
- [AX-08a–f](demo-ru.md#четыре-трассы-к-накопителю-мэ) uses 25-byte requests. Flags 4/5 index the GT list for a bottom MV port. The second list combines active ME Drives (6/7), receiving LV Chest Buffers (8/9) and water-ready MV Chemical Baths (10/11). The type must match the index. Bit 0 selects the initial bend order. Resolve the index only within that port list on the current server page. Recheck the saved room, ticket, revision, permissions, reservations and page before the final slice. Four L routes plus the live port take at most 253 samples in the central 48×48 district. Plain transparent glass, tin item and bronze water pipes use all six face bits only during the server check. Open installed pipe joints disqualify the run. The survey byte and bridge encoding are unchanged. Reply with the serial alone on rejection or 20 bytes with four bills in the order D6, F6, then D6 and F6 with opposite bends. The client rejects incomplete results. One snapshot per request. No saved route, grid data, assumed supply, cable edits or inventory operations.
- [AX-08g/h and AX-09e](demo-ru.md#от-шахты-до-станка) keep the 25-byte branch request and add either 16 (D6) or 32 (F6) to flags 4–11. The server derives both shaft runs and both empty reserves from the approved plan. Bound the union including the port to 256 samples. Reply with two bill headers and serial (12 bytes) plus the AX-09j bitmap below, or just the serial (4). Guide selectors 4/5 consume the quoted serial for A/B. Repeat authorization, revision, page and live route checks, including spare clearance. Require identical installed masks on the chosen run. Reply with the serial and one byte per active cell (0 missing, 1–64 for six connection bits plus one). Never send a whole campus. The client checks the bill and watches loaded chunks, receiver identity, masks and empty lanes every five ticks. AX-09f filters only the HUD and geometry. The descending elbow belongs to the riser, the last horizontal block to the shelf, the last vertical block below the underfloor branch to the hatch. A complete phase is skipped. The guide never loads chunks or places blocks.
- [AX-08i/j and AX-09g](demo-ru.md#от-буфера-mv-до-стояка) add flag 64 only to shaft MV requests (84, 85, 100, 101). These requests take 27 bytes. The unsigned short is twice the zero-based source index plus the bend swap bit. The server enumerates the current page in Z/X order, upward outputs at floor + 1 before downward outputs at +4, within the central district. Other requests still take 25 bytes. Rebuild and match the choice, revision, prior serial and reservations before projection. Recheck both endpoints, path and reserve with full permissions within 256 distinct reads, after the sliced page check. Reject loss at or above 128 EU. The client stops on source unload, replacement or rotation. AX-09h reconstructs both ends of each open contact from the same verified masks, including the endpoints. A fully installed route with open contacts can be inspected. A fully joined run has nothing to project. No source NBT, chunk tickets, inventory or power changes.
- [AX-09i](demo-ru.md#продолжить-трассу-по-секторам) stores one optional `gtieCampus.lastRouteV1` in the operator’s persisted data after the server accepts a projection. The 12 integers hold revision, bay, slot, floor, local input X/Z, port code, material, flags, local source X/Z and face. Flags 1, 2, 4 and 8 select F6, B, Z first and swapped lead. No source uses −1, −1 and face 0. Opening that revision prepends the 48 bytes to the usual ready payload under reply ID 7. Old saves use ID 3. Ignore invalid hints. Replacing the revision drops the hint. Resolve current ports by coordinates and faces, then request a fresh quote. Neither access nor a price survives.
- AX-09j–l add one low-bit-first gap bit per segment of each clear shaft alternative in A/B order, padded with zeros to a byte. The client derives both lengths and rejects bad padding, inconsistent counts and trailing bytes. Bound the reply to 76 bytes including the serial. Use matching builds. Count repeated visits to a sector by path position. A contact belongs to its downstream segment, or to the last segment at the receiver. Phase buttons and the sector filter use the same full server recheck as the unfiltered guide. The client retains every mask and checks the entire reserve. No extra request fields or per-frame world scans.
- [AX-09m–q](demo-ru.md#общая-смета-зала) add CampusPassageSync IDs 7/8 for a main-floor room and one shaft alternative, 9/10 for projecting the room and 11 for the bill response. Inputs keep the 25/27-byte route format. No client coordinates, materials or claimed credits. The server resolves the saved entrance, floor, street facade and existing service run. Each position has one role, identical requests coalesce and conflicting uses block the bill. Retained stone, dirt or grass is separate from matching cobble.
- The survey is rechecked in 256-cell slices, then one atomic pass spends four existing check slots on at most 256 utility and 768 room positions with the original watched-chunk and access checks. The reply adds a status and at most 192 bytes of two-bit occupancy to the 76-byte shaft response. An inaccessible cell withholds the room breakdown. The projection rechecks the ticket, revision, reservations, both ports, the selected segment masks, spare and the full room snapshot. Sector and course filters only affect the display. No new save keys. Foundations, the other three walls and the roof are outside this bill.
- AX-09p/q keep manual progress local to the guide. Every five client ticks or on a row change, check the full approved room and selected route. A newly matching visible cell advances the guide. A removed credit, hidden edit, wrong block, changed connection or missing chunk stops it. Show at most 128 nearby gaps within 24 blocks for up to 1,200 ticks. The crosshair uses the hit face and visible set, without another ray trace or a packet. The material count includes the whole row in the selected scope. Only another server quote can credit real changes.
- [AX-09r–v](demo-ru.md#зал-со-всех-сторон) extend this path for main-floor street rooms at least four blocks high. IDs 12/13 quote A/B and 14/15 project A/B. Prefix the 25/27-byte request with one unsigned stage byte. Use 1 for the whole room, 2 for the deck with threshold and route, 3 for the roof infill and 4–14 for successive wall bands of up to three rows. Reject unsupported bands and require the same stage and reviewed snapshot before projection. ID 16 returns the bill for the outstanding serial. Use matching builds.
- Four check slots still cover at most 1,024 reads after the survey. Reserve up to 256 for both shaft variants, spares and ports. The room can use the balance. A single bill reply is bounded by 333 bytes including the serial, status, two-bit room credits and shaft masks. Oversize rooms return no partial totals. Recheck the entry clearance and route even on a separate roof. Wall bands own the corners and top rim. Only whole and base include the run in their totals. The original front-only option remains separate. No foundation or load estimate.
- Sector selection follows the sector ID across replies on the same route, returning to all if absent. H filters the indicated material within one row. Alt+H pages at most 128 nearby gaps at a time. Neither hides changes from validation or sends a packet. Only a visible, nearby target can advance local progress. Changing rows clears the filter. No project format change.
- [AX-09w–y](demo-ru.md#два-зала-и-переход) use stage codes 32–35 for slot 0–3 in the opposite saved street bay. Storey stages use the separate range below. Both main-storey rooms need facing X entrances and height ≥3. Traverse overlapping 2×2 pads west to east, turn at local X 71–72 if needed and require two clear blocks above every pad, including two columns inside each door. Coalesce the two deck footprints, threshold cells and shared passage. Count the selected shaft once. Preserve the 1,024-read, 26/28-byte request and 333-byte reply limits.
- West deck, passage, east deck and sector selection filter client counts and visible gaps only. The next-gap button cycles in atlas order past complete and cable-only sectors. All paired projections compare the entire server quote again, including the other room and headroom. A filter grants no authority and persists no credit. AX-09aa adds an optional construction shortcut alongside the separate route.
- AX-09z maps only the quoted deck in the 48×20 south street inset. Merge adjacent cells with the same status, sector and zone once per opening. Picking resolves to an existing deck coordinate, then applies the same zone and sector filters used by the table. No extra reads or network messages. A fresh bill clears the inset.
- [AX-09aa](demo-ru.md#возврат-к-стройке) writes the last accepted construction filter to the operator’s optional `gtieCampus.lastBuildV1` int array. The 12 route words plus part, zone and sector belong to one revision. A later cable projection can replace `lastRouteV1` independently. Older saves without this field retain the route button. CampusSync response 8 adds a 51-byte construction hint to the 48-byte route prefix. No world samples, totals, approvals or inventory contents are saved with it.
- Scoped CampusPassageSync projection IDs 17/18 prefix the 25- or 27-byte request with unsigned part and zone plus signed sector (−1 for all, otherwise 0–80). Only paired stages accept a specific zone. The server checks the full previous quote, current access, revision, geometry and fresh readings, and requires missing material in the requested scope. The 1,024-read limit still applies. Resume requests a new quote and permits inspection of a completed sector without granting a projection.
- AX-09ab–ad derive navigation, the room slice and its counts locally from that bill. A slice excludes clearance cells and the separate cable run. It selects a starting Y within the guide for this session. Changing the row or sector never reduces the footprint rechecked before or during a projection.
- [AX-09ae–ag](demo-ru.md#этаж-двух-залов) use 64 + 4 × page + opposite slot, at most 115. Page 0 owns both decks, thresholds and the link. The next pages own up to three perimeter rows each. A final infill page exists only for rooms at least four blocks high. Refuse nonexistent pages, non-deck link scopes and unscoped storey projections. Ordinary stage codes and existing save fields are unchanged. Use matching client and server versions.
- Each quote and guide request checks the port survey, then visits the stages twice, finishing on the requested page. One stage per granted tick costs up to 1,024 samples including the shaft alternatives, spares and ports. Repeat the authorization, plan, reservation and selected cable checks each tick. Retain two bits per position on the server to compare all stages, including hidden credits. Sequential passes cannot give an atomic snapshot of a moving world. The live overlay monitors its active stage, passage clearance and route. Obtain a fresh quote to refresh other stages.
- Keep the existing section request and scoped projection formats. Storey replies add one byte identifying the checked page code, which can differ from the requested one on failure. Only success carries the selected page credits and a 26-byte summary (16-bit unfinished page mask and six installed/missing pairs of unsigned shorts). Even charging 256 bytes of credits and both 32-byte shaft masks gives at most 360 bytes including the serial. No hidden coordinates or partial totals on an unknown result. The client adds the selected route only once. No support estimate or automatic placement.
- [AX-05 twin entrances](demo-ru.md#три-зала-с-общим-входом) applies one undoable draft change to an unpinned two-room street bay. A shared quarter turn is needed only if their Z intervals overlap. Retain both areas, relative gap, finishes, windows and slots. Center two 2-block doors, check both approaches, then use the existing layout, reservation and authorized revision checks on save. A new revision drops the old route and stage shortcuts.
- AX-09ah–ai use unsigned codes 128–205, computed as 128 + 6 × page + index. The six indices name opposite slot pairs 01, 02, 03, 12, 13, 23 in that order. Keep the lower slot on its old side and use zone 4 for the higher slot. The two share a bay and height. Check actual rectangles to separate recessed rooms from the common street. Rebuild both crossings and coalesce identical requirements by world position before charging the shared hall, approaches and selected run. Incompatible roles, inaccessible cells, excess budget or a stale page refuse the entire group. The existing packet sizes, sampling caps and saved word count still apply. A group covers at most three rooms on the main level.

- [Avenue facades](demo-ru.md#фасад-мастерской) use bay 30 or 31, one saved main-floor room and its inside wall X. Keep the two entrance rows open to a height of two. The four panel flags set sill height. Plain glass and two upper lamps where space permits complement the selected masonry. A graphite preview defaults to cobble. The finish is a local bill choice. No new save fields.
- CampusDeckSync IDs 7 and 8 carry ticket, serial, bay, slot, section/band and finish in 16 bytes. ID 9 echoes serial and status in five. The upper nibble selects frontage (0), whole room (1), perimeter (2) or roof infill (3). The lower nibble selects the zero-based band, always zero for roof alone. Frontage requests retain their original encoding. Update client and server together.
- Quote and guide each check authorization, revision, current sites, visible room and approach, incremental page freshness and the selected band. A frontage covers 3 × (depth + 2) × (height + 1) including a supporting course. Its final check uses two 256-read allowances, at most 396 samples. It projects at most 100 positions.
- [Room sections](demo-ru.md#стены-и-крыша-зала) keep a two-wide threshold clear on both sides, including transverse and corner doors. Three courses per band. The perimeter owns its corners, lintel and top row. On the last band a combined guide also fills the roof inside the rim, extending from the street side. A separate roof requires its rim and the course beneath. Final check reserves four 256-read allowances. At width and depth 20 the upper bound is 80 supports, two rings of 228 and a top plane of 484. The page with its margin must fit the campus. The guide refreshes every ten client ticks and draws the next 96 missing blocks at most. No archive credit or full-street clearance claim.
- [Atrium deck](demo-ru.md#настил-атриума) uses the same four WALK bands as CampusLayout. Two-wide strips exclude the inner lane and both southern hatches. Ten disjoint phases per storey or a free interval of 2–12 rows use a fresh Survey, never archived air. CampusDeckSync carries a 17-byte body (ticket, serial, storey, edge, offset, length, finish) and a 10-byte reply (serial, issue, row, installed mask). One active check and one queued descriptor per open panel share the existing SurveyUI budget. The server reconstructs world coordinates, rechecks the page in slices of up to 256 cells, then samples at most 224 cells in one final pass with owner, site and revision checks. A guide consumes a matching quote and repeats verification. The client checks at most 24 local positions every ten ticks and stops on missing support, obstruction or unloading. No new NBT, construction, inventory transactions or remote reads.
- [D6/F6 stair connection](demo-ru.md#лестницы-d6-и-f6) shares CampusStair's two flights for rises 4–8. The lower and upper approaches go north around the 2 × 2 service opening. Six existing deck positions per storey are mandatory, excluded from stair credit and cost. Only the two runs, landings, approaches, four turn piers, riser bases and glass at the well and turn are quoted. The side riser stays free. Survey adds upright cobblestone stair codes 22 (+Z) and 23 (−Z) before the existing feed range. Update both sides together. No save format change.
- The same handler accepts separate 14-byte stair requests for quote and projection (ticket, serial, side, finish). The 5-byte response attests the immutable inputs by serial and status. The client derives counts and the first obstacle from the identical page. The server requires a saved plan, current permissions and reservations, one matching unused quote for projection, a fresh whole-page check and a final pass using two of the existing four check slots. The 10 × 11 footprint needs a one-block border, one layer below and two above. Both the final dependency pass and the local overlay check every ten ticks stay within 512 reads each. No tile or chunk creation. The overlay checks local occupancy after closing the window. It cannot attest subsequent server-side permission changes. Reopen for a new authoritative check.
- Only readable machine faces one block above the first floor on the current page are offered. The service view can open CapacityView with that exact position. Pair selection stays within the workshop list. CapacitySync retains its single outstanding request and server-side inspection. Returning restores the in-memory walk. The eye view samples at most 19 × 19 nearby columns and uses the same cached perspective texture as the gallery. Saving never stores the service path or the list of machines.
- CampusLayout reconstructs room envelopes per named level. The server validates intent against the window's survey and rechecks the reservation revision and the page before saving. One protected column vetoes nearby volumes on every floor with a one-block margin. Saved sites veto intersecting volumes. The map archive records no machine type or future access. Exclusions beyond recorded sites depend on the open page. The 3D view makes no estimate, projection or world changes.

[D06 #23](https://github.com/Defou1ts/GT-Industrial-Evolution/issues/23) extends A1/A2 in the experimental build only. Install matching versions on both sides. This is a manual guide, with no construction or ordering API.

- SurveyUI checks the held tool and both endpoints on each slice and rotates the queue after 256 positions. At most eight slices run per server tick. Unknown, unsupported and private positions stay distinct. A survey spans multiple ticks. Its maximum payload is 8,211 bytes. The snapshot is local to one viewer and may age.
- Selecting a column pins it for the window. For persistent protection, reserve a footprint on a known, rechecked plane. The optional v1 array `PlayerPersisted.gtieArchitectSites` holds up to eight disjoint rectangles, each at most 16 × 16. These personal planning limits cover every Y in their dimension. They grant no building or access rights. To release, include the complete reference plane in a new scan and confirm the displayed rectangle. The server checks the current window, revision and prior list. Releasing your own entry needs no tile inspection.
- The last 32 position, size and finish edits are undoable. The active plan and three named copies in `PlayerPersisted.gtieArchitectVersions` accept the original seven integers for cobble. Stone bricks and quartz use v2 with one extra integer, 1 or 2 respectively. Only plain metadata zero qualifies. Arbitrary block IDs and functional substitutions are unsupported. The book format stays v1 and names stay at 1–12 characters. Recall is local. Writes check the previous record and reject conflicts with reserved areas, even for copies made before reservation. Unknown formats stay untouched. Update both endpoints together for the new survey categories and packet format.
- [Workshop bays](demo-ru.md#секции-цеха) use v3 for both active and named records. Nine integers preserve the v1 geometry, floor code and a fixed palette number (1–16). Subtract one for the frame, window, lighting and facing option bits, in ascending order. Plain decks keep v1/v2. Reservations always store just v1 geometry. Update both ends together.
- Each bay is three blocks along X, two to six deep and four high, repeated up to five times. The two-high aisle runs parallel to X. The facade faces −Z or +Z. Plain glass or light blue stained glass (3), quartz or stone brick, cyan or yellow stained clay (9 or 4) and glowstone are the only shell materials. The server rechecks all four levels and a one-block perimeter for the material list, save, copy, comparison and projection. This part costs at most 544 cells per bay group. The margin permits air or known terrain and plain paving at floor level, with air above. Changed, private, missing, obstructed or unsupported cells prevent approval. The live client can only compare visible blocks, and hides the guide when coverage is lost. No port routing or support simulation.
- [AR-13](demo-ru.md#стройка-по-этапам) divides a saved v3 workshop into two to five three-column bays in ascending X. Each requires the previous bay. Validate the entire dependency graph, including completed bays. The same survey pass groups missing blocks by bay. CHECK and PROJECT still verify the full footprint, aisle, expansion ends, approaches and reservations. Only the display filter is local. A change in another bay suspends the guide. Reopen on a fresh survey to advance or repair. No progress flag, packet, new save format, placement, inventory access or order.
- [AR-17 roads](demo-ru.md#дорога-и-диспетчерская) use v5 with nine integers. Styles 65–80 reuse the frame, glazing and light flags. The fourth bit mirrors the terminal and shop window. Length 6/9/12/15 along X, depth 4–6, clear passage 2–4 wide with supported approaches. The last three blocks along X form the control room. Only an owned Data Cable may occupy the rear socket in the margin. No cable routing or capacity is inferred.
- Survey codes 19–21 distinguish permanent oak foliage (Minecraft 1.7.10 ItemLeaves sets bit 4, BlockLeaves ignores decay if set), a local owned MK I and an owned Data Cable. Only the geometry is counted. An unbuilt terminal stays in the bill and newly placed hardware needs a fresh server survey. The editor never opens a network, queries telemetry or assumes a cable is connected. Use the normal terminal session for fresh permission and network checks.
- [AR-18 manual routes](demo-ru.md#кабель-в-шахтах-моста) use a saved v4 bridge with the +Z service strip. Each end selects the surveyed contact below the floor or above the three-block rise. Count the span from column 1 through width − 2 once and three blocks per upper end. A GT5 5.09.54.265 1× copper cable is rated 128 V, 1 A and 2 EU loss per block per full packet. No junction, load, available charge or actual delivery is inferred.
- Survey bytes 24–27 distinguish down/up 1×1 MV buffers and preserve activity. An extra 64 on valid horizontal face pairs marks verified vertical MV inputs on the supported Bender, Wiremill and Chemical Bath. Read these as unsigned bytes. Check both sides, covers and energy API on the server. Codes 28–30 encode accessible vertical ME Drive faces. AE2 rv3-beta-1095 checks the existing active proxy, security permissions and connectable sides. Avoid lazy node creation. No inventory, grid identity or channel count is transmitted. Update both sides. No NBT changes.
- The existing CHECK and PROJECT requests revalidate the entire bridge and surveyed strips. Local routing also rejects protected service faces, incompatible contacts and missing shaft layers. The guide checks the footprint and visible endpoint occupancy every ten ticks. Resurvey for face, access or grid changes. The conduit cannot be shared.
- [AR-18 installed copper](demo-ru.md#достройка-трассы-mv) uses codes 168–231 for six GT attachment bits on an existing, unpainted, uncovered 1× insulated copper cable (MTE 1366). GT5 pipe tiles return the default owner UUID. Require edit access on every side before reading the tile. Check the host, age, back-reference, material, insulation and ratings. Outside a bridge duct the sample stays unsupported.
- Reject off-axis branches, a different riser and ME over copper. Charge the missing length only in the material estimate. Nominal loss still uses the full run. Mark a cable once if a needed face is disconnected beside an installed segment or a qualified machine. A face pointing at a future block proves no connection. The client can invalidate an existing quote using visible pipe identity and attachment changes. A single residual placement face on a server-verified isolated cable grants no connection. See the [client regression](qa.md#d06-installed-copper). Only the server survey and recheck can grant credit. No new packets or persistent fields.
- [AR-18 installed ME glass](demo-ru.md#достройка-трассы-мэ) uses survey bytes 232–247 for D, U, W, E in the bridge plane. Only the exact transparent AE2 PartCableGlass in its own TileCableBus qualifies. Reject side parts, facades and off-plane links. On rv3-beta-1095 the server reads the node immediately after isActive confirms that it exists, then checks EXTRACT, CRAFT and BUILD before reading connected sides. No grid traversal or inventory calls. The client compares synchronized visible faces and part identity only to invalidate a checked projection. Resurvey after power or security changes.
- [AR-19 water](demo-ru.md#водяная-трасса) reuses the checked +Z duct. On GT5 5.09.54.265, require an owned LV Super Tank with untagged water, an uncovered vertical output toward the duct, auto-output enabled and both void modes off. Require an owned MV Chemical Bath with a horizontal panel and outlet, both vertical inputs available, and room for ordinary water. No simulated transfer. Resurvey after changes.
- In the existing unsigned survey byte, 250–253 retain tank direction and activity. 34–55 and 248–249 retain 12 bath face pairs, activity and MV eligibility. Codes 106–118 encode at most two D, U, W, E faces of medium bronze GT pipe 5122. Reject branches, covered, painted or input-disabled pipe, foreign fluids, mixed materials and disconnected neighbors. The tooltip rating is 120 × 20 L/s. Actual flow, shared capacity, heat and item paths are unknown. No NBT changes. Use matching client and server builds.
- [AR-19 items](demo-ru.md#предметная-трасса) checks two enabled, owned and unpainted GT5 LV Chest Buffers. One uncovered back must face the selected shaft. Require a horizontal back and two open vertical inputs at the other end. Slot availability, filters and live rates are unknown. The nominal rating of one stack per 40 ticks comes from the pinned medium tin item pipe, ID 5591. No inventory details travel to the client.
- Reuse impossible qualified MV face combinations in the same unsigned byte. Codes 124, 138 and 152 preserve the activity bit in the next code and denote downward output, upward output and a horizontal receiver. Empty pipe codes are `120 + 12 × (mask >> 4) + (mask & 3)` for at most two D, U, W, E connections. Check all edit faces before reading the pipe. Reject restrictive, painted, covered, branching, disconnected and mixed runs. PROJECT checks the snapshot again. The client checks visible pipe ID and faces and only draws missing positions. The route choice lasts for this view. The named v4 bridge and packet sizes are unchanged. Update client and server together.
- [AR-16 crossings](demo-ru.md#смотровой-мост) use v4 with nine integers like v3. Style 33–48 stores the frame, glazing, extra light and optional +Z service strip in the low bits of style minus 33. A v3 record cannot acquire a crossing implicitly. Both formats use the same bounded request and slot limits. Update both endpoints. Survey categories 17 and 18 distinguish upright cobblestone stairs rising east and west (Minecraft 1.7.10 metadata 0 and 1). They share one item in the bill.
- The span runs along X for 6, 9, 12 or 15 blocks. Both entrances require supported, clear approaches across all walking lanes. A one-block rise at each end leads to a transparent deck with two clear blocks above and glass guards. Walkway width is 1–3. The optional service row adds one block of depth, up to six total. Require clear exterior access with a solid service floor. Keep the row under the covers and vertical shafts at X offsets 1 and width minus 2 clear. The guide marks the shaft space with amber dashes. No utility placement, throughput or robot clearance claim.
- AR-15 reads the main panel (`MTEBasicMachine.mMainFacing`) and configured output (`BaseMetaTileEntity.getFrontFacing()`) on GT5 5.09.54.265 only after the owner and live host checks. In the existing byte, 32 + 2 × (6 × main + output) + active stores two distinct Forge directions with a horizontal main. Other GT hosts keep only the activity category. Reject malformed pairs and use matching builds. Draft and book NBT are unchanged.
- In addition to the perimeter, check the surveyed strips two cells out horizontally, and immediately above and below. Reject proposed solid cells across these faces, changed orientation or access and unqualified machines in these strips. No reads outside the selection. A cropped survey provides no evidence about external ports. Up to 892 reads for 15 × 6, still 1,024 including terrain. This local clearance policy does not model covers, side inputs or a connected route.
- The aisle estimate takes the minimum light at foot level from the nearest planned glowstone via clear air, starting at 15 and subtracting the Manhattan distance. It excludes other sources, daylight and modded light behavior. Signs in the depth-tested guide follow the exact named geometry and carry a one-based bay index. Prefer the selected or just stored slot, otherwise the first match. No sign is placed or billed.
- For plain decks, before saving, copying or projecting, the server compares the available floor and two headroom layers with the visible categories in the snapshot (up to 768 cells). Terrain requests recheck every surveyed layer inside the footprint, capped at 1,024 cells. Rejected edits require a new survey. Changes inside one category, such as swapping dirt for grass, are indistinguishable. No background subscription, raw tile data or inferred drops.
- Terrain compares Y and Y+1. It assumes continuous stone, grass, dirt or plain cobble to the bottom of the survey and at least two layers above the proposed surface. Other solids, fluid, unsupported columns, cavities, locked columns and missing coverage prevent a firm estimate. Gross fill assumes cobble. Paving the deck is a separate alternative. Nothing is deducted for expected drops.
- Forge 1.7.10 RenderWorldLastEvent draws a depth-tested local wireframe after the server verifies the saved rectangle. The HUD identifies the finish and counts visible clear, finished, obstructed, cramped and unknown columns. WorldClient supplies block differences only within previously visible columns, never tile data or authority. Reopening after a restart requires a fresh survey. Third-party claims and continuous permission updates after the window closes remain unqualified.

### Sizing a surveyed line

[AR-11 and AR-12](https://github.com/Defou1ts/GT-Industrial-Evolution/issues/23) use the [D02 F01 and F02 reference maps](https://github.com/Defou1ts/GT-Industrial-Evolution/blob/0b1c163b187e1e7ee42c6af219d277f70ff50679/docs/design/D02-module-catalog.md). Pick an owned MV or HV Bender or Wiremill in the survey, even behind another block. **Throughput** reads one machine. **Recalculate** and **Limits** repeat the server check. An open survey, matching player, tool slot, dimension, loaded coordinate, owner, faces and current recipe are required. One outstanding request per window, at most once every ten ticks. The client sends a serial and three local bytes per machine. The reply carries plain recipe stacks and counts, no NBT, identities or inventory snapshot. Targets stay in this window.

Leave a second batch in one input slot and the exact selector installed. The native map lookup and overclock must match the running yield, duration and EU/t. Unknown metadata, special requirements, chance yield, fluid, mixed feed, a stall or an idle machine give no rate. The normal pattern and loading paths retain their port checks. This reader probes no insertion. No orders or persistent changes.

- The nominal ceiling for an identical lane is 1,200 × yield / paid ticks. Set the assumed utilization explicitly. Section size is four, including utilities. Required lanes, sections and whole missing units round up from exact fractions. Changing a field hides the old result until a new check. The peak covers processing only.
- **Limits** compares independent bounds in new items over the next 1,200 loaded ticks with no exchange. The in-flight operation has already consumed its input. Subtract only remaining ticks and EU, require the GT half-minimum charge threshold before each subsequent cycle, and fit whole batches in free output space. Finished stock counts only against free space. Use the lowest bound. Actual routing, replenishment, cooling, uptime and real elapsed throughput remain unverified.
- **Two machines** holds the first selection and cycles B through the other readable machines in the current cut. Each request checks both coordinates on the same server tick, at most two native lookups. Repeated positions, unavailable machines and mismatched tier, map, circuit, exact stacks, ticks or EU/t yield no total. Success adds a second set of four counts to the shared recipe. Compare the sum of each machine’s minimum with the target at full load, independently of the hypothetical structure and utilization fields. No sharing of power, stock or output space.
- [AR-22 replay](demo-ru.md#прогноз-на-1200-тиков) requests a new authorized profile through the same throttled path. Each machine now uses 12 bytes. Progress is an int, stored EU, the GT start threshold and the feed bound are unsigned shorts, output room and recipe yield are unsigned bytes. Both bounds are rounded to whole batches in output units. Repeat the yield to reject a different batch size even when both bounds divide evenly. The profile is 37 or 49 bytes on success, excluding the serial. Drop old lengths and reject invalid ranges. Update both sides together. No new world data.
- CycleTrace advances to the next completion, power stall or 1,200-tick horizon. Both lanes advance by the same time with independent budgets. At most 64 completions and one partial stall per lane give at most 132 checkpoints including both endpoints. A full output blocks progress conservatively. A later start requires the GT charge threshold. Only productive ticks after the snapshot add to cost. No restart penalties, external power, arrivals, delivery, thermal effects or measured real-time rates. Navigation uses the same trace until refresh or exit.
- The target shell tier follows the proposed D02 capacities of 4, 8, 12, 16 and 32 sections. The reference process retains its own tier and selector. Installed machines elsewhere, district mastery and future modules are never assumed. This is sizing for a future layout. No structural certification, automatic placement or upgrade.

## D00 experimental MV line meter

E1 measures **one GT MV cable** with direct connections. Face the output of an MV steam turbine, gas turbine, combustion generator or battery buffer towards the cable. Connect the energy inputs of the MV Bending Machine, Wiremill or [Chemical Bath](#fitting-a-lot-to-the-mv-tank). Multiple supported loads can share the junction. Leave the machines' battery slots empty. Own all the devices, allow edits and wait until they have ticked for over a second. In normal tool mode, sneak-right-click the cable with the LV Configuration Tool. Stay within eight blocks with the tool in the same slot. No MK I, cover, confirmation, stored configuration or new packet is required.

The first server tick end sets the baseline. The next 20 complete ticks give EU totals for this junction. Generation includes fuel converted to EU retained inside the generator. Consumption counts paid recipe steps, even when running on a machine's own reserve. Deficit is the positive part of recipe use plus MK I consumption and delivery losses minus generation. It describes the completed interval, without predicting demand from stalled recipes. Battery output is the debit at the buffer, excluding conversion inside the buffer. Positive internal reserve means net EU drawn from the generators, machines and controllers, negative means net charging.

GT5 5.09.54.265 exposes rounded averages. The read-only adapter checks the raw five-slot I/O counters and cursor continuity, including transfers on either side of each device tick. Every delivered MV amp must reconcile the 130 EU source debit with 128 EU minus the cable loss at the loads. A load's input minus its raw storage change must match its paid progress. A connection bit left by GT placement is treated as an open end only while the accessible neighbor remains air. The meter reports unknown for unsupported equipment, unexplained flows, missing counters, changed connections or lost access. A second cable is supported in the layout below. The meter never follows unloaded branches or extrapolates a base total.

### Measuring two adjacent MV cables

E1b extends the same tool gesture to a short line with separate supply and load ends. For example, build this layout at one height. The arrows show EU flow.

| West | Center | East |
| --- | --- | --- |
| | | MV Bender ↑ |
| MV steam turbine → | 4× copper cable → | 4× copper cable |
| | MV battery buffer ↑ | MV Wiremill ↓ |

1. Connect the two insulated GT cables to each other. Face the output of the turbine east and the optional battery buffer north into the first cable. On the second cable, connect the Bender to the north and the Wiremill to the south, with both machine fronts facing away. Leave the machine input faces clear and the machines' battery slots empty. Set both selectors to 1. Feed a steel ingot to the Bender and one bare copper wire to the Wiremill.
2. Use the [LV Configuration Tool](#content-001a) in normal mode. Hold sneak and right-click **either cable**. Keep the tool selected and stay within eight blocks for 20 full ticks. No confirmation is needed. The meter reads existing operation and never starts a recipe.
3. Read the extra losses row in EU. The source spends 130 EU for every 128 EU sent. Each of these two copper cables loses 2 EU per amp, so the load receives 124 EU. The three amounts already form part of the reported loss. The source end is always listed first, even if you clicked the other end.

### Measuring MK I on a shared MV line

**E1d.** Connect your enabled Industrial Controller MK I directly to the same GT cable as a supported machine and source. Run the same 20-tick measurement. The MK I row counts controllers, total EU actually spent and ticks when at least one controller lacked power. Each running controller pays 16 EU per tick. A controller with only 14 EU left can show a shortage even though its buffer is above zero. A fully stalled line can show zero deficit because no work was paid for. Check the shortage count before sizing the supply.

**E1e.** Keep all sources on the first cable. Connect a second cable to the first, move the machine to the second and leave MK I on the first. On a line with loads at both ends the extra row totals EU **received** at each end. It includes energy stored for later. Read the recipe and MK I rows to see what was spent.

| One packet from an MV buffer | Source debit | Source loss | First 4× copper | Second 4× copper | Received |
| --- | ---: | ---: | ---: | ---: | ---: |
| Controller at first cable | 130 EU | 2 EU | 2 EU | 0 EU | 126 EU |
| Bender at second cable | 130 EU | 2 EU | 2 EU | 2 EU | 124 EU |

These positions are examples. Clicking the far cable leaves the source end first in the report. All packets count against the first cable's amperage limit. Only packets for the far end count against the second. An opposing source makes the direction ambiguous. Move its output to the supply end. If the reading is still unknown, check ownership, enable MK I, remove any third cable or unsupported device, check both connections and measure again. A missing debit sample invalidates the reading. No zero is substituted. [In-game evidence](qa.md#d00-e1d-and-e1e-shared-mv-power)

## D00 experimental bending patterns

1. Aim a powered **full block ME Interface** at an accessible item input of your adjacent MV Bender or [MV Wiremill](#mv-wiremill-and-plate-patterns-on-one-grid). Leave the correct reusable circuit in the Bender (1–24). For steel and copper ingots to plates use circuit 1. Leave the interface without a Crafting Card.
2. Configure the first stock slot to maintain ordinary blank patterns. Supply the blanks in ME and wait until they are physically present in the interface. The tool only uses that local stock. AE2 can refill it from storage.
3. Put up to three input samples in hotbar slots 1–3 or [choose one recipe in NEI](#choosing-a-recipe-in-nei). Hold the [Configuration Tool](#content-001a) in another slot and sneak-right-click the interface. Verify its coordinates, selector, exact quantities, EU per operation and proposed pattern slots. The first eligible sample for an output wins. Outputs already advertised in ME or installed here are conflicts. Rows with missing blanks, a closed input or no free slot are skipped.
4. Close to cancel or confirm the displayed ready rows together. Each installation exchanges one blank for one ordinary AE2 processing pattern in the same block. The samples and selector stay in place. After an interruption, reopen the first interface to [check the installation report](#checking-the-last-installation). Ordering, output return and power for processing are separate.

This experiment supports plain deterministic item recipes with one consumable and one fixed selector. The server queries GT5 and computes overclocked costs for the MV machine. It requires both sites loaded and editable, machine ownership and AE2 BUILD, CRAFT, EXTRACT and INJECT. A quote expires after 600 ticks. The server matches the open window, revision, tool, grid, node, target and fresh plan before paying. Each subsequent write checks the next row and remaining blanks again. It only uses free slots within installed pattern capacity. A notification failure triggers a readback of both native inventories. If the original debit can be reversed safely, the blank goes back. A verified write stays paid. An unexpected replacement or an ambiguous balance stops the batch for inspection. There is no GTIE pattern store, automatic submission or retry.

### Installing on two ME Interfaces

Place two full ME Interfaces side by side on the same powered grid, with each output aimed at a separate MV Bender you own. For example, place B one block south of A and both Benders one block east of their respective interfaces. Check that the west side of each machine accepts items. Set both selectors to 1. Stock one blank in slot 1 of each interface. Put steel, copper and steel ingots in hotbar slots 1–3. Hold the Configuration Tool in a different slot.

1. Sneak-right-click A. The initial review targets A alone. A second address is available only with exactly one eligible neighbour. Check both addresses, selector numbers and physical stock. If B is missing, check grid access, direction, ownership and the installed selectors. Multiple eligible neighbours leave A in single mode.
2. Select **Use A + B** to review both. Rows prefer A, B and A in that order. A row can use the other machine if its preferred destination cannot take it and both machines are the same type. Mixed pairs keep fixed assignments. Check the assigned letter, item counts, processing EU and slot on every ready row. In this example the repeated steel plate is excluded. **A only** restores the original review. Switching or closing spends nothing. See the [paired review](images/p1b-split.png).
3. **Install** (or **Encode and install** in the full review) approves the visible ready rows. The server prices the same destinations again, including both physical pattern inventories while grid publication catches up. A change before acceptance invalidates the plan. After a successful write the next row must still match its original assignment and both blank balances. If a later operation fails, already installed patterns stay paid. Reopen before deciding what to do with the remainder.

Use matching builds on both sides. For hotbar samples the extra review travels from server to client. Only the choice of scope and window revision return. The server determines destinations, quantities and pattern data. [Client comparison and restart](qa.md#d00-p1b-two-me-interfaces).

### Planning a move between Benders

Use two [side-by-side full ME Interfaces](#installing-on-two-me-interfaces) with separate MV Benders, active on the same grid. For ordinary plates put circuit 1 in each machine. A is the interface you open. This plan reads already installed patterns. No sample, stored goal or blank supply is required.

1. Sneak-use the Configuration Tool on A and choose **Plan A→B**. The neighbouring **Install** action still spends blanks to encode new patterns. The plan has no installation button.
2. Check both addresses and selectors. Each row shows the original slot, input, output and either a distinct destination or a reason to skip it. Arrows page through the snapshot three rows at a time. For a blocked input check the machine face, circuit and current inventory. Review conflicting outputs in ME. The first nine slots count by default. Each installed pattern capacity card enables nine more, up to 36.
3. Close and reopen after any change. For the opposite direction, start at B. The server checks permissions and both machines again at the time of the request. It never locks slots or takes a pattern. AE2 can still send work to the original. There is no verified way to pause and drain just this provider and recover an interrupted move.

Use matching builds for request 19. [Game evidence](qa.md#d00-p1q-bender-pattern-layout) · [RU demo](demo-ru.md#план-размещения-шаблонов).

### MV Wiremill and plate patterns on one grid

For a single [MV Wiremill](images/p1c-wire.png), aim the interface at its item input. Leave selector 1 in the machine and put one bare 1× copper wire in a sample slot. Clear unused sample slots. Check **one wire → four fine copper wires** and confirm. One local blank pays for the processing pattern. The sample stays in your hotbar. No crafting job starts.

GT5 5.09.54.265 registers the Advanced Wiremill at MV. The workbench rows are motor, cable, motor / circuit, hull, circuit / motor, cable, motor. Use four MV motors, two insulated 1× copper cables, two MV circuits and one MV hull. The two cables in this recipe differ from the bare copper wire used as a sample. See `MTERecipeLoader.registerWiremill`, `GTModHandler.addMachineCraftingRecipe` and `ProcessingWire`.

For [both products together](images/p1c-mixed.png), point interface A at an MV Bender and B at an MV Wiremill. Set both selectors to 1. Supply one blank to each. Put a steel ingot in slot 1 and a bare copper wire in slot 2. Sneak-right-click A with the tool, select A + B and confirm. The same item can produce different outputs in these machines. In a mixed pair slots 1 and 3 always target the clicked interface, slot 2 targets its neighbour. Missing blanks or a blocked slot never redirect a recipe to the other type.

Check the output on an ME Drive with a fine copper wire target. At zero held and incoming, [five missing rounds to eight](images/p1c-lot.png). This is a preview. To manufacture, provide inputs, GT power, a return path and an available crafting CPU, then review and confirm the order separately. [Evidence and limits](qa.md#d00-p1c-wiremill-patterns)

### Choosing a recipe in NEI

Keep the Configuration Tool selected. Open the GT Bender or Wiremill recipe in NEI and hover over its output. Press **Ctrl + P**. A chat message identifies the product and circuit. You can leave the ingot or wire in storage.

1. Within 1,200 player ticks, sneak-right-click the powered full ME Interface aimed at the matching MV machine. The first screen still shows hotbar samples. Select **NEI → A** to replace them with the one recipe. A always means the interface you clicked.
2. Check the input, output, MV cost, circuit and destination slot returned by the server. For circuit 1, try one iron ingot for one plate on a Bender or one bare 1× gold wire for four fine wires on a Wiremill. If the recipe fails validation, check the machine, circuit and access, then pick the recipe again. For a duplicate, check existing patterns in ME.
3. **Encode and install** spends one local blank. Closing the review spends nothing. The fixed circuit stays in the machine. Manufacturing requires materials, power and a separate confirmed order.

The choice is consumed on requesting a review. The client supplies an untrusted search key containing the machine type, selector and exact item identities and counts. A fresh server quote has its own confirmation ticket. Server checks run again on installation. The hotbar and adjoining machine are excluded from this review. Only plain single-input, single-output deterministic recipes with one reusable circuit qualify. [Checks](qa.md#d00-p1d-nei-recipes)

### Discovering plates from ME stock

Use a powered full ME Interface pointing into an owned MV Bender on program 1. Check that the input side accepts ingots. Leave the interface without a Crafting Card and configure its first stock slot for up to three blank patterns. Supply that many in ME and wait for them to arrive locally.

1. Leave the ingots in ME. With the Configuration Tool selected, sneak-right-click the interface and select **ME plates** or **ME plates A** in a pair. A is always the clicked interface. This review ignores hotbar samples, staged NEI choices and new placements on B.
2. Check the input, output, EU and destination slot on each row. The server looks up physical stock in GT material ID order. It skips outputs already advertised in ME or found in the local pattern slots. It proposes up to three new recipes. A missing blank or slot blocks the affected row.
3. Close to cancel, [choose one plate](#choosing-one-plate), or use **Encode and install** once for all ready rows. Each installed pattern costs one local blank. If the eligible list changes before acceptance, reopen and review it. After a partial result check the slots first. Reopen to find the next group.

Only canonical GT ingots with a deterministic one-to-one plate recipe on this machine qualify. Craftable-only entries, fluids and tagged stacks do not supply an ingot. Discovery and installation leave ingots in ME. Manufacturing still needs a separate confirmed order. [Measured checks](qa.md#d00-p1e-plates-from-me-stock)

### Discovering plates on two Benders

Use [two adjacent full interfaces](#installing-saved-goals-across-two-benders) on one powered grid. Point each at the input of an owned MV Bender using circuit 1. Keep blanks in the first stock slot of each interface that will install a pattern. Leave both without Crafting Cards.

1. Sneak-right-click A with the Configuration Tool and open **ME plates A+B**. With a staged NEI pick, the shorter label is **ME → A+B**. This reads actual ME ingots without consulting your hotbar, [saved targets](#installing-plates-by-stock-goal) or [watch history](#tracking-unseen-plates).
2. Check up to three new recipes in material order. A gets first choice. If A is full, lacks a blank or cannot take this ingot, the review checks B's own input, capacity and blank stock. Products with existing patterns on either interface or the ME grid are skipped, including alternative recipes. Check both addresses, machine costs and blank totals. To install just one row, choose its offered destination.
3. Close to cancel or **Encode and install** to approve. The server rechecks the proposal. If access, available ingredients or assignments changed, reopen A and review again. Each installed pattern spends one blank at the displayed site. Order plates separately. [Checks](qa.md#d00-p1o-paired-me-discovery)

### Installing plates by stock goal

**By goal** reaches plates beyond the first three stored materials. Use the same MV Bender and interface setup as [ME plates](#discovering-plates-from-me-stock).

1. In Stock Manager, save the desired plate as a target using its hotbar sample. The sample stays with you. Leave the corresponding plain ingot in ME.
2. Sneak-right-click A with the Configuration Tool and choose **By goal** (**Goals A** when paired placement is available). The server reads your saved targets in order. Only exact, untagged GT plates with supported recipes on this machine appear. Wires and circuits remain in the stock list. The goal amount is for later ordering. A single pattern covers any quantity.
3. Check the slot and cost. Existing outputs and missing ingots use no blank or slot. Add a missing ingot to ME or refill the first blank slot, then reopen. Close to cancel. The default confirmation applies to every ready row. [Choose one](#choosing-one-plate) to give that plate priority. A changed target list requires a fresh review.
4. Check the installed patterns before retrying a partial result. Production requires a separate order in Stock Manager. [Checks](qa.md#d00-p1f-saved-plate-goals)

### Choosing one plate

With one blank or just one remaining slot, use **Only this** to give a later row priority. The button also lets you buy one pattern when several are ready. This works with **ME plates**, **By goal** on A and the [plate watch](#tracking-unseen-plates) on the clicked program 1 MV Bender.

1. Check the plate, its ingot and the first available slot on A in the single-pattern preview. Other rows reserve nothing here. If there is no blank or slot at all, supply one first. Missing ingredients and existing recipes still block installation.
2. **Back to list** restores the batch preview at no cost. Closing cancels. Confirming the single preview uses one blank and leaves the ingot in ME. Order production separately.
3. If the server rejects a changed plan, reopen the interface. For paired goals see [direct placement](#choosing-the-interface-for-one-goal). NEI picks and hotbar samples keep their existing controls. [Checks](qa.md#d00-p1k-one-plate)

### Tracking plates across a pair

Use the [two-Bender setup](#discovering-plates-on-two-benders). If A is full and three eligible recipes are still waiting, track those materials without spending the last blank at B.

1. Open **ME plates A+B** from A. **Track A+B** remembers up to three displayed materials, including rows without a blank or slot. This also works on an empty page. **Rebind A+B** replaces just the previously tracked pair and its history.
2. Return to the same A after adding another eligible ingot. **New at A+B** opens the next unseen group. Closing the initial screen leaves the group unread. Reviewing marks it seen. If both watches are active, **New at A** checks the single Bender independently.
3. Review the exact recipe and site. Choose **Encode and install** to pay the local blank or close without installing. After all new groups are reviewed, **Last at A+B** checks the last group again. Installed outputs disappear. Order the plates separately from the ME Drive.
4. Use **ME plates A+B** and **Stop A+B** to clear just the pair history. Reversing the two interfaces, changing either input direction or changing AE2 storage identity requires an explicit rebind. No background scan. Use matching builds. [Checks](qa.md#d00-p1p-paired-plate-watch)

### Tracking unseen plates

Use the [single MV Bender setup](#discovering-plates-from-me-stock). The clicked ME Interface is A, even when it was the second interface in a paired review. Use matching builds.

1. Open **ME plates** on a program 1 Bender. Choose **Track plates at A** to remember the displayed materials, up to three. You can start with an empty list. **Move watch to A** replaces the previous selection and its history. Neither action installs a pattern.
2. Sneak-right-click the selected interface again with the Configuration Tool. Opening checks live storage and the Bender input. **Unseen plates** offers up to three eligible materials you have yet to review, even if earlier proposals still occupy the normal list. Closing the initial window leaves them unread.
3. Opening the new proposals remembers those rows. With no further unseen materials, **Last review** checks the most recent group again against current stock, recipes and slots. A restock of a reviewed metal does not prompt again. **ME plates** still works independently. Choose **Stop tracking** there to clear the history.
4. Check each ready row and choose **Encode and install** to pay one local blank per pattern. For production, place a separate confirmed order in Stock Manager.

One single-site watch per player, bound to the dimension, interface, input direction and AE2 storage number. The [pair watch](#tracking-plates-across-a-pair) has its own history. Replacing or splitting a grid may require selecting the destination again. No background scan, automatic craft or change to the three stock goals. [Checks](qa.md#d00-p1i-plate-watch)

### Installing saved goals across two Benders

Use the [two-interface setup](#installing-on-two-me-interfaces) with two MV Benders on program 1. Both full ME Interfaces need to be on the same powered grid, each aimed at a different Bender you own. Keep each blank in stock slot 1 of the interface that will pay for the pattern. The ingots stay in ME. Use matching client and server builds.

GT5 5.09.54.265 registers the MV Bender workbench recipe in MTERecipeLoader.registerBendingMachine. The rows are piston, wrench, piston / circuit, hull, circuit / motor, cable, motor. GTModHandler.addMachineCraftingRecipe resolves the parts at tier 2 to MV and the cable to 1× insulated copper.

1. Save up to three plate goals. Sneak-right-click A with the Configuration Tool. Choose **Goals A** for local placement or **Goals A+B** to allow both destinations. The latter requires exactly one eligible neighbour. The lower **Use A + B** control is for hotbar samples.
2. Check the blank cost per site, addresses and numbered slots. Saved goals use A first. When A is full, out of blanks or cannot accept a specific ingredient, the paired review checks B's own input. Existing products stay protected. A Wiremill or another program cannot receive a saved plate goal.
3. Confirm the ready rows once. Each new pattern costs one blank from its shown interface. Changes to the reviewed plan require a new review. After an interruption inspect both inventories before retrying. Manufacturing still needs a separate confirmed order. [Checks](qa.md#d00-p1h-paired-plate-goals)

### Choosing the interface for one goal

To keep a particular pattern on the production line that has power or output capacity, open **Goals A+B** as above. A is always the interface you clicked. Check the two addresses.

1. The list still shows the A-first batch. Choose **To A** or **To B** on a plate to preview that pattern alone. Each available site must accept the ingredient and have a free pattern slot and its own blank. A single pattern can use a slot reserved for an earlier row in the batch.
2. Verify the new address, first available slot, processing cost and local blank cost. **Back to list** restores the original batch for free. **Encode and install (1)** pays only at the selected site. A changed plan stops the installation. Reopen and check the slots before retrying.
3. Installation creates no order. A separate approved order in Stock Manager uses ordinary AE2 crafting. Installing a pattern at B cannot guarantee ME will choose B if several providers offer the product. Use matching builds for the new paired review. [Checks](qa.md#d00-p1l-directed-plate-placement)

### Checking the last installation

Sneak-right-click the original interface A with the Configuration Tool. After an interrupted installation the report opens first. After a completed installation choose **Report** on the initial list. You can read the last batch even after changing the samples in your hotbar.

- The fraction counts verified installations. Each row identifies the input, output, site and numbered pattern slot. The totals beside A and B count the blanks paid at each interface. A question mark means the payment could not be verified. Check local stock before another installation.
- **On opening** describes the slot when you opened A. Moving a paid pattern leaves its charge on record. An inaccessible neighbour gives an unknown result. Reopen A to refresh these readings.
- **Back to list** shows this window's new plan. Check the assignments before confirming anything else. Viewing the report never spends a blank, resumes a batch or starts production.

Only your latest accepted plan is kept, including single-pattern installs. A new accepted plan at another site replaces it. Use matching builds on the client and server. [Interruption and restart checks](qa.md#d00-p1m-pattern-receipts)

### Reviewing the remaining patterns

On the [last installation report](#checking-the-last-installation), choose **Review remaining**. Leave your hotbar as it is. This works with the original interface A, or A and the original B for a paired installation. Both machines in a pair must still be accessible.

1. Only unpaid rows with an empty original slot qualify. An uncertain payment stays excluded even if its slot is empty. If no row qualifies, check the recorded slots, blank balances and access first.
2. Check the quantities, EU, destination slots and local blank costs on the new review. An existing output, missing local blank or lost pattern capacity blocks that row. If the server cannot reproduce the recipe or the plan changed, check both setups and reopen A.
3. Close to keep the report and spend nothing. **Encode and install** confirms the ready remainder and replaces the last report with this new batch. A freed earlier slot never redirects a recipe. Manufacturing still needs its own order.

Use matching builds. [Approval and restart checks](qa.md#d00-p1n-remaining-patterns)

### Comparing existing patterns

Open a hotbar, NEI or [saved goal](#installing-plates-by-stock-goal) review. Unfiltered **ME plates** continues to skip occupied outputs. Use matching client and server builds for the new review fields.

- **Same in/out** means the plain ingredient, product and their quantities match the proposed processing pattern. The circuit and EU cost refer to the proposed machine. AE2 does not certify the machine or program behind a remote pattern.
- **Other recipe** shows the proposed input and output on the left. The ME line gives the existing ingredient and quantity. The right side gives its yield for that same product. Hover for full names and the proposal cost.
- **Compare** opens the fixed recipes for one product, including the same recipe in several visible slots. The first row shows the proposal. An exact input/output pair comes first in the ME list. Check the ingredient, count, yield and location of each entry. The same recipe number in several slots identifies physical copies. Grid publication alone adds no extra copy. Use the arrows for more locations and **Back to list** to return to the reviewed plan.
- A local match identifies its slot in A or in paired B. **On ME grid** means the window has no visible slot for this recipe. **Check patterns** remains for unsupported or uncertain inputs, substitutions and unbounded lists. Inspect those patterns in AE2. **In plan** means a previous row already proposes this output.

Comparing cannot select an execution route or replace an existing recipe. Only ready rows consume blanks after confirmation. If the comparison changes, reopen and review again. Installation never submits a job. [Single recipe checks](qa.md#d00-p1g-pattern-comparison) · [Multiple recipes](qa.md#d00-p1j-multiple-me-patterns)

## D00 experimental fluid batches

Use the [Configuration Tool](#content-001a) for one local Chemical Bath recipe. No controller or ME order is required. The GTNH Core 2.9.99 assembler recipe for Super Tank I takes four LV circuits, two aluminium plates, one MV electric pump, one pulsating iron plate and one Hermetic Casing I at 30 EU/t for 100 ticks. This setup needs MV components.

The MV Chemical Bath uses the GT workbench recipe in `MTERecipeLoader.registerChemicalBath` at tier 2. Top row left to right — MV conveyor module, glass, 1× copper cable. Middle — MV electric pump, glass, MV conveyor module. Bottom — MV circuit, MV machine hull, MV circuit. The tier mappings are in `GTModHandler.addMachineCraftingRecipe`. These are the GT source recipes. Sourcing and crafting the hardware in a full owner session remain unverified.

1. Place a GregTech **Super Tank I** (LV) at the bottom, an **MV Chemical Bath** directly on it and a single accessible vanilla chest on top. Own both machines. Turn off the tank's auto-output and void modes. Keep its top fluid outlet, the bath's bottom fluid inlet and top item inlet clear. Supply normal GT power to the bath for processing.
2. Use an enabled, idle bath with empty item inputs and an empty fluid output. The first item output may already hold the same product. Put one stack in the first chest slot. Its size is the default request. You can [choose a smaller lot](#choosing-a-chemical-bath-lot) before approval. The bath input and Super Tank may already hold the same plain recipe fluid. Either may be empty. Mixing fluids or using a tagged fluid blocks review. Other chest slots stay untouched.
3. With no controller selected, right-click the **tank** with the tool. Check the bath position, recipe, fluid in each tank, shortfall and proposed draw. Only plain deterministic one-item, one-fluid recipes yielding one item with no other products, tools or selectors qualify. The whole requested lot must fit the bath and one output stack.
4. For 16 coal dust, the GT recipe takes 125 mB of water per dust. With 500 mB in the bath and 750 mB below, the default waits. Add 750 mB to the Super Tank, reopen and confirm to draw 1,500 mB for all 16. Alternatively, without topping up, explicitly allow ten and then confirm. This draws 750 mB and leaves six dust in the chest. Closing or expiring the window discards that choice. If the bath already has 2,000 mB, confirming all 16 leaves the Super Tank untouched.

Use matching builds for the [fluid review](qa.md#d00-f1b-water-already-in-the-bath). The server checks the active window, tool, owner, edit access, loaded tiles, ports, available capacity and exact item and fluid stacks again. Moving water between tanks invalidates a review even at the same total. One confirmation fills only the shortfall in the physical input tank before loading the bath's single item input. GT retains both while unpowered and charges its normal recipe costs when processing resumes. All three blocks reside in one chunk. This path uses native inventories with no GTIE escrow file, concurrent ME debit, automatic retry or background refill.

### Fitting a lot to the MV tank

The tool now opens even if one chest stack would use more than 32,000 mB. **Select** sets the largest count that fits this bath for the recipe. It does not reserve fluid, arm a partial batch or submit an order. You can still select fewer items. Check the recalculated draw and confirm separately. A shortage of stock or output space can still require a smaller lot or a separate one-time exception. Oversized lots never qualify for that exception.

For a later-game example, use the EV Assembler with eight Kevlar Fibers and selector 8 for 15 seconds to obtain one Woven Kevlar. Each piece takes 1,000 mB of Polyurethane Resin in the bath to make a Kevlar plate. With 64 pieces in the chest and 64,000 mB in the Super Tank, select 32 and confirm. Half of each supply stays in storage. The MV bath does not bypass the EV material gate. Match builds on both sides.

While the bath runs, [measure the MV cable](#d00-experimental-mv-line-meter) to distinguish recipe consumption from charging. The reading spans all supported loads on the junction, so use a dedicated branch for a bath-only reading. [Evidence](qa.md#d00-f1e-and-e1c-mv-bath-capacity-and-power) · [RU demo](demo-ru.md#кевлар-и-питание-ванны)

### Choosing a Chemical Bath lot

Leave the whole supply in the first chest slot. Open the Super Tank with the Configuration Tool. **Batch** shows requested items / items in that slot. Pick 1, 8, 16 or 32, use minus and plus for other amounts, or **All** to reset. The tank draw, fluid deficit, chest remainder and first output slot update before payment. The original output stack limit still applies to the supply. The 32,000 mB fluid limit applies to the chosen lot. This feature does not combine slots.

For 64 coal dust, 500 mB in the bath and 3,500 mB in the Super Tank, choose 16. Confirming draws only 1,500 mB, leaving 48 dust and 2,000 mB below. With only 750 mB below, 16 costs 750 mB more than you have. Top up and reopen, or allow ten once and then confirm. This leaves 54 dust. After allowing a partial batch, close and reopen to change the request. Both the choice and the exception expire with the window.

Use matching client and server builds. A confirmation includes the requested count and the opening revision. The server checks the entire original stack again, even when the reduced quantity would still fit after a change. A partial approval for 16 cannot authorize a request for 64 that happens to allow the same ten operations. [Checks](qa.md#d00-f1d-chemical-bath-lot-size) · [RU demo](demo-ru.md#размер-партии-в-химической-ванне)

### Repeating a batch with products in the bath

Keep the same column and the first chest slot. Leave only the exact plain product of the next recipe in the first item output. GT checks this slot before starting each operation. Other output slots must be empty. The tool does not count their spare room or move prior products. For recipes requiring empty outputs, empty the machine and request one operation. Recipes whose item changes during GT unification are unsupported.

With 16 coal dust and 2,000 mB available, [48 hydrated coal dust](images/f1c-repeat.png) allow all 16. At [49](images/f1c-waiting.png), the default waits. Remove one product and reopen to load all 16. Alternatively, allow a [smaller batch](images/f1c-partial.png) once and confirm 15. GT consumes 1,875 mB in those 15 operations. The last dust and 125 mB remain. At [64](images/f1c-filled.png) neither choice can move anything.

The displayed count is limited by both water and remaining output space. The server checks the exact previous product count and type again on confirmation, even if a change would leave enough room. Use matching builds. The review carries two additional counts. GT owns production, energy, storage and ejection. [Action comparison and cold restart](qa.md#d00-f1c-repeat-bath-batches)

## D00 experimental HV fabrication pair

M1a uses the two physical GregTech machines as F01 and F02, each with one lane, its own power input, selector and native output inventory. This is a manually operated local experiment for D02, outside the MV release. A single chest between the machines is the shared buffer. No external item pipe, conveyor, ME interface, controller or recurring order is needed.

1. In one chunk, place your **HV Bending Machine**, a **single vanilla chest** and your **HV Wiremill** in a straight horizontal row. Point both output sides inward. Keep the main faces on other sides, allow input on the output sides and turn off automatic item output. Leave the chest accessible. Supply GT power separately.
2. Start with both machines enabled, idle and empty. Set circuit 1 in each. Put two steel ingots in chest slot 1 and two single copper wires in slot 2. Leave slots 3 and 4 free. The input counts must be whole recipe multiples. Either input can be empty.
3. Right-click the chest with the [Configuration Tool](#content-001a) without sneaking or selecting a controller. Check each input, projected output, selector, EU/t and time per cycle. The return line shows goods already in the machine. Confirm once to exchange the displayed stacks. Closing cancels.
4. Let GT finish. Reopen and confirm to move two steel plates to slot 3 and eight fine copper wires to slot 4. To repeat, stage the next inputs in 1 and 2 **before** reopening. The same confirmation collects the last products and supplies the new material. If a slot fills, clear it and review again.

The server checks owner, edit and port access, distances, tile references, stack identities, selectors and capacity again at confirmation. A blocked lane stops the exchange. No material is created from a forecast. Future room in the chest is checked at review and submission but is not locked against other writers. Finished goods remain in native GT inventories until collected. Only plain dry recipes with one consumable, a reusable selector and a single guaranteed output are eligible. Reject recipes with other products, chances, special conditions or NBT instead of discarding anything. No new save format, background polling or forced loads.

This first pair uses a chest and complete HV machines in place of the eventual custom section hardware. The full Fabrication core, section structure, configurable routes, transfer budgets and module upgrades in #15 remain open.

## D00 experimental HV section

M1b adds a second layout for the [HV pair](#d00-experimental-hv-fabrication-pair). Separate the mixed supply from finished goods. A hopper can feed the whole square. Both machines route finished items into one physical **HV Chest Buffer**. The original straight layout still supports manual pickup.

1. Craft the GT buffer at a workbench. Place a crafting chest, HV Machine Hull and HV Conveyor Module across the top row and one HV circuit under the hull. Use the existing LV [Configuration Tool](#content-001a). No ME system is needed.
2. Build this horizontal square in one chunk. Use your own machines and buffer. Put a collector under the buffer and point its output down. Keep the inlet chest single and accessible. In this example, the Bender faces north with output south. The Wiremill faces east with output west. Enable automatic item output on both, set both selectors to 1 and supply power separately.

   | West | East |
   | --- | --- |
   | HV Bending Machine | Single vanilla chest |
   | HV Chest Buffer | HV Wiremill |

3. Feed two single copper wires and two steel ingots through a hopper above the chest. When the supply has settled, right-click the chest with the tool in normal mode with no controller selected. Review the two source slots, quantities, products and costs. With the copper wire first, choose **Swap inputs** to send the ingots to the Bender and the wire to the Wiremill. Confirm once. GT produces two steel plates and eight fine copper wires and transfers them to the common buffer. Each new load requires another review and approval.

With two or more occupied slots the tool uses the first two in chest order. It tests both assignments. If both work, the first stack defaults to the Bender. Switch assignments to see the other products and costs before committing. The switch alone moves nothing. Each machine takes whole cycles up to one output stack. Extra material stays in the chest. Each offered assignment must pass the same dry recipe restrictions as M1a. A blocked lane, changed source count or missing permission cancels the whole load. Keep the output path free. Two distinct compatible buffer slots must be available at approval. Later transfers, storage and any backpressure are native GT behavior. GTIE neither reserves future capacity against other writers nor spawns a predicted product. There is no GTIE inventory, save migration or ongoing dispatcher.

### Selecting HV batches

M1c and M1d apply to the square above. Both machines must be ready. Opening the tool, editing the numbers, switching inputs or closing the window moves nothing. Review the products again after switching inputs. It resets both cycle counts to the limits for the new assignment.

- **Two stacks (M1c).** Enter a positive whole number of recipe cycles for each machine. The two limits reflect the inputs, one output stack per lane and room in distinct buffer slots. **1/2** rounds the displayed limit down. **Max** fills it. Check the input, output, remaining stock and total EU before confirming. With nine steel ingots first and six single copper wires second, set 3 and 2. GT takes three ingots and two wires. Six ingots and four wires stay in the chest.
- **One shared stack (M1d).** Leave a single occupied slot with material that both recipes can use. The window starts at one cycle each. Each limit accounts for the cycles selected on the other machine. Both rows show the same remaining stock. For ten steel ingots, set 3 and 2. GT makes three steel plates and four single steel wires. Five ingots remain. For the next identical batch, choose **1/2** on the Wiremill, then **Max** on the Bender and confirm.

The server accepts only the displayed assignment, window revision and two cycle counts. It recomputes the recipes, checks ownership, access, inputs and buffer space again, then debits a shared slot once. A stale count, zero, overdraw or invalid assignment cannot queue a partial transfer. An accepted load goes directly to the native input slots. It can wait there for EU through a restart. No continuous refills. Keep the same GTIE build on both sides for the new window format. The straight pair keeps its original protocol.

### Loading one machine

For M1e, use the same [square](#d00-experimental-hv-section) and tool with no controller selected. Right-click the Bender or Wiremill itself on a face without a monitoring cover. The single-machine window shows the inlet coordinates, the active recipe, the source slot and the cost of the chosen number of cycles. Right-click the chest for the original two-machine order. The straight layout stays unchanged.

1. Put the material in one of the first two occupied slots of the inlet. Wait for the hopper to settle. If both stacks fit the selected machine, **Other stack** switches the source and resets the cycle count to that stack's limit.
2. Enter whole cycles, use **1/2** or keep the maximum. Review the count and press the load button once. Closing the window cancels. Each new batch needs its own approval.
3. Only the selected machine needs to be idle. A second machine can be processing or holding a previous load. Both machines and the buffer must still belong to the player and be accessible. One compatible slot with enough space in the HV buffer suffices for this load. GT handles output contention after approval.

The server resolves a unique adjacent square in the same loaded chunk from the actual clicked host. The client chooses a quoted source and sends the window revision and one count. A second count, an expired interaction, a changed input stack or insufficient output space cannot debit the chest. The server only writes to that slot and the selected machine. The pending selection expires with the screen. Native GT inventory and energy are the only persistent state for this job.

### Passing a batch to the next section

M1f connects two [HV squares](#d00-experimental-hv-section) without an external item pipe or an inventory on the tool. Place both in one chunk. Each uses its own single inlet chest, Bender, Wiremill and downward-facing HV Chest Buffer. Keep both machines on selector 1 for this example and enable their automatic outputs into their own buffer. Supply each machine with GT power.

Top view, north at the top. Buffer 1 touches inlet 2 on its west side. Leave the space below buffer 1 empty so GT holds intermediate products there. Put a collector under buffer 2. Keep the top of inlet 2 open so you can also reach it by hand.

| West | | | East |
| --- | --- | --- | --- |
| | | Bender 1 | Inlet 1 |
| Bender 2 | Inlet 2 | Buffer 1 | Wiremill 1 |
| Buffer 2 | Wiremill 2 | | |

1. Load two steel ingots and three copper ingots into inlet 1 in that order. Approve both jobs at the chest. Wait for the plates and single copper wires to reach buffer 1.
2. With the Configuration Tool in normal mode and no controller selected, right-click buffer 1 on an uncovered face. Check the destination coordinates. Select the copper wire, enter 2 and approve the transfer. Closing cancels. Four wires and both plates stay in buffer 1.
3. Right-click Wiremill 2 with the tool. Approve a single load of two cycles. Collect eight fine wires under buffer 2. Transfer alone never orders processing or schedules another batch.

In single-material mode the server accepts one plain, untagged stack. Both modes exclude tagged stacks. It checks both squares, ownership, distance and GT side extraction. The chosen material must fit one of the first two occupied input positions after delivery. An existing matching stack with space takes priority. The window shows its remaining capacity as a limit. A changed source, changed selected destination or lost permission cancels the offer. Only the 27 storage slots are eligible. The buffer's last configuration slot is excluded. Keep native extraction below buffer 1 clear of competing inventories. The tool does not pause ordinary GT transfers.

### Sending two materials together

M1g uses the [same two squares](#passing-a-batch-to-the-next-section) and the LV Configuration Tool. Leave the second inlet empty or use two compatible stacks with room. Keep selector 1 on both upstream machines and on Wiremill 2. Set **Bender 2 to circuit 2** for double steel plates.

1. Approve two steel ingots and three copper ingots at inlet 1. Wait for two steel plates and six single copper wires in buffer 1.
2. Right-click buffer 1 with the tool. Choose the plates, press **Add second material** and select the copper wire if necessary. Each line has its own quantity. Set both to 2 and check both balances. **Remove second** returns to one material.
3. Approve both transfers together. Four wires remain at the source. The second chest receives two plates and two wires. The machines wait.
4. Right-click inlet 2 with the tool. Review one bending cycle and two drawing cycles. Approve the load to produce one double steel plate and eight fine copper wires. Collect them below buffer 2.

The two rows must use different item identities and different destination slots. The shared limit is 64 items, including both rows. An empty chest uses slots 1 and 2 in selection order. A nonempty chest accepts a pair only when both fit within its first two occupied stacks after transfer. The server rechecks access and both quotes before writing. A stale row cancels the whole transfer. Closing the window cancels it too. Use matching GTIE builds on both sides because the transfer preview now includes the empty-inlet flag.

### Splitting one stack between two HV sections

M1h supplies two separate production lines from one physical HV Chest Buffer. Use the same [LV Configuration Tool and HV section parts](#d00-experimental-hv-section). Build three squares in one chunk, as shown from above with north at the top. The two single chests touch the west and south faces of the source buffer. Leave those faces open for GT extraction. Keep the space under the source buffer empty and put a collector below each receiving buffer. Keep the inlet chests accessible.

| West | | | East |
| --- | --- | --- | --- |
| Buffer A | Wiremill A | Source Bender | Source inlet |
| Bender A | Inlet A | Source buffer | Source Wiremill |
| | | Inlet B | Wiremill B |
| | | Bender B | Buffer B |

1. Use your own HV machines and buffers. Point each machine output toward its own buffer, enable automatic item output and point all three buffer outputs down. Keep front faces clear of the input and output. Supply GT power and set the selectors to 1.
2. Load three copper ingots in the source inlet. Approve three cycles at the source Wiremill. Wait for six single copper wires in the source buffer.
3. With no controller selected, right-click the source buffer with the tool. Choose the wire stack. Check the two inlet coordinates. The default shares are equal and leave any odd remainder behind. Enter 2 for A and 3 for B. Approve the split once. One wire remains in the source. Closing cancels.
4. Right-click each receiving Wiremill separately with the tool and confirm its load. Collect eight fine wires below A and twelve below B.

Choose the same source slot for both sections to split one stack. Both shares must be positive and fit the same plain source stack, up to 64 items total. Both destinations must have room among their first two active stacks. A stale balance, changed owner or unavailable port cancels the whole split. A single adjacent section keeps the existing one- or two-material transfer. There is no recurring order.

### Sending different materials to two HV sections

M1i uses the [same three squares](#splitting-one-stack-between-two-hv-sections) and the LV Configuration Tool. The west line will bend steel and the south line will draw copper. Put selector 2 in Bender A and keep selector 1 in the other machines. Enable automatic output into each section's own HV Chest Buffer. Keep the space below the source buffer clear and collect below A and B.

1. Feed two steel ingots and three copper ingots to the source inlet. Approve the Bender and Wiremill load there. Wait for two steel plates and six single copper wires in the source buffer.
2. With no controller selected, right-click that buffer with the tool. Each inlet has its own list of stacks. Check the coordinates and use the stack buttons to put plates on A and wire on B. Select materials first. Changing a selection resets both quantities. Matching stocks in the receivers take priority in the initial suggestion.
3. Set A to 2 and B to 3. Check both balances and approve once. Three wires stay at the source. Closing cancels. The two machines still have empty inputs.
4. Right-click Bender A and approve one cycle. Right-click Wiremill B and approve three. Collect one double steel plate under A and twelve fine copper wires under B.

Both quantities must be positive and total at most 64. Choose two different materials or the same physical slot for an equal or custom split. The two-inlet preview changed, so use matching client and server builds. A changed source or destination balance, insufficient space or revoked access stops both deliveries. GTIE keeps no extra stock and does not repeat the order.

### Collecting two materials from two HV buffers

M1j supplies one production line from two others. Use the [LV Configuration Tool and HV section parts](#d00-experimental-hv-section). Build three squares at one height in one chunk. The top row faces north. A and B supply C.

| West | | | East |
| --- | --- | --- | --- |
| Inlet A | Wiremill A | | |
| Bender A | Buffer A | | |
| Bender C | Inlet C | Buffer B | Wiremill B |
| Buffer C | Wiremill C | Bender B | Inlet B |

1. Use single vanilla chests as inlets. Leave the lid of C visible. Use your own HV Benders, Wiremills and Chest Buffers. Point each machine's item output at its own buffer and enable automatic item output. Keep the main face away from both ports. Point buffer outputs down, leave air below A and B and put a collector below C. Allow side extraction towards inlet C. Power the machines through GT. Set Bender C to circuit 2 and all other selectors to 1.
2. Put two steel ingots in A and three copper ingots in B. Use the tool to approve Bender A and Wiremill B individually. Wait for two steel plates and six single copper wires in their respective buffers.
3. With no controller selected, right-click a straight edge of the **top** of inlet C with the tool, without sneaking. Avoid the corners. Choose **Manual transfer** if the output planner or a saved pair opens. Verify the two source addresses, stacks and balances. Select the stacks before editing amounts. Set two plates and three wires, then approve once. Closing cancels. Three wires stay in B.
4. Right-click the **center** of the lid and approve the two machine loads together. Collect one double steel plate and twelve fine copper wires below C.

Each source must have C as its only neighboring receiving section. For manual transfer choose different plain materials, at least one of each and at most 64 items in total. Both must fit among the first two active stacks of C. The preview prefers existing stacks. If either balance, permission or port fails revalidation, neither delivery proceeds. There is no scheduled transfer or automatic order. Use matching client and server builds for this preview.

### Collecting several orders and choosing a work limit

M1cp and M1cq use the [three HV squares](#collecting-two-materials-from-two-hv-buffers). Keep all three in one loaded chunk, under cover. Give A and B a clear extraction side towards the single inlet C. Keep air below both supplier buffers, point the output of C into a collector and power each working machine. No MK I is required.

1. Set the receiving Bender to circuit 2 and the Wiremill to 1. At C [save the pair](#reusing-a-pair-of-hv-recipes) with two copper plates and three single copper wires, one bending cycle and three drawing cycles. Saving replaces your personal preset. Remove the samples.
2. For two orders, prepare four copper plates in A and six single copper wires in B. With selector 1, bend four copper ingots at A and draw three at B. Enable automatic output to each local HV Chest Buffer.
3. Use the unbound [Configuration Tool](#content-001a) on a straight edge of C's lid. The first review still offers one order. Use **+** to [review two orders](images/m1cp-transfer.png). Check both directions, projected buffer balances and receiving cycles. The striped part of a bar is the amount to move. Solid fill is already in C. Hover for full names and source coordinates.
4. Optionally choose **Work** to [enter a working tick limit](images/m1cq-time.png). The slower machine determines the time for each complete order. For this pair one order takes 150 productive ticks. A limit of 299 allows one, 300 allows two if the stock and output space suffice. [Below 150](images/m1cq-blocked.png), increase the limit or go back. **To editor** changes only the review. This estimates productive ticks and recipe EU. Allow extra time for startup, power interruptions and transfers.
5. Approve the transfer once. Leave the tool in the same slot and right-click the center of the lid within 600 server ticks. [Approve loading separately](images/m1cp-load.png). Keep power connected. Collect two double copper plates and 24 fine wires. To change a stale transfer, reopen the edge and review a fresh offer.

For several orders, one stack of each distinct material must cover the shortages. A [single saved pair](#collecting-a-saved-pair-from-mixed-hv-buffers) also accepts split stacks. The limit also respects the 64-item transfer cap and the receiving buffer. Swapping the producers keeps the cycles associated with the correct machines. With one plate and two wires already in C, [three orders need five more plates and seven more wires](images/m1cp-reverse.png). The saved pair stays at 1 + 3.

### Sizing two-buffer transfers on stored EU

Use the [Configuration Tool and three powered HV squares](#collecting-two-materials-from-two-hv-buffers). Set Bender C to 2, the other selectors to 1. Save [one bending and three drawing cycles](#collecting-several-orders-and-choosing-a-work-limit) at C. Keep the two input types in different supplier buffers.

1. Right-click a straight top edge of inlet C. Choose the desired batch count. **EU 1/3** means the machines can finish one of three selected batches without more power. **?** means the reading is unavailable. Check permissions, the saved pair and both selectors, then reopen.
2. Press **EU**. Read the [stored and required EU](images/m1cr-charge.png) for each machine. GT checks for enough EU to start every cycle. A full Bender cannot cover a Wiremill shortfall. The right column shows what the pair can make together and how much would wait. If the requirement exceeds capacity, keep supplying power and use the ordinary transfer.
3. **To editor** selects only whole batches covered by both machines. Check the debits in the [revised transfer](images/m1cr-transfer.png). Approve the transfer, then right-click the center of C's lid with the same tool in the same slot within 600 server ticks and [approve loading](images/m1cr-load.png). Each approval checks the charge again. If it falls before loading, the materials stay in C. Recharge and reopen. **Manual mode** returns to ordinary planning before the transfer.

No EU is reserved or moved by the tool. The count assumes no other drain. A change in charge never increases an order automatically.

### Checking missing materials across two HV buffers

M1cs uses the [three HV squares](#collecting-two-materials-from-two-hv-buffers) and one [saved pair](#reusing-a-pair-of-hv-recipes) with two distinct inputs. Use the same build on both sides. The display needs access to both suppliers and an idle receiver with the saved selectors.

1. Save one bending cycle for two copper plates and three drawing cycles for three single copper wires at C. Remove the samples. Leave two plates in buffer A and one single wire in B.
2. With the unbound Configuration Tool, right-click a straight edge of the top of C's inlet. The [stock view](images/m1cs-missing.png) shows two more wires to make. The two directions identify the suppliers. The inlet counts once, even when [one supplier has no matching items](images/m1cs-compact.png).
3. With selector 1 in Wiremill B, one copper ingot yields the missing two wires. If production is already running, leave the view open. The amounts refresh every ten server ticks. [Unknown stock](images/m1cs-unknown.png) blocks review. Check permissions and the saved pair, then reopen.
4. When the [stock is sufficient](images/m1cs-ready.png), choose **Review transfer**. The server checks the actual slots again. [Approve the transfer](images/m1cs-transfer.png), then right-click the center of C's lid with the same tool and [approve loading](images/m1cs-load.png) within 600 server ticks. Collect one double copper plate and twelve fine wires below C.

The view sums accessible stacks. When both materials are short at C, the [combined review](#collecting-a-saved-pair-from-mixed-hv-buffers) can take split stacks across both suppliers. If C already holds both amounts, use the center of its lid. **Manual transfer** opens the editor when an alternative is available. Watching, waiting and opening the editor spend nothing. A ready saved pair still opens directly in the regular review.

### Collecting a saved pair from mixed HV buffers

M1ct uses the [three HV squares](#collecting-two-materials-from-two-hv-buffers). The two suppliers may each hold some of both ingredients. No sorting chest, external transfer pipe or extra controller is required. Use matching builds.

1. At C set the Bender to circuit 2 and the Wiremill to circuit 1. Put two copper plates in the first inlet slot and three single copper wires in the second. Right-click the lid center with the Configuration Tool and no controller selected. [Save the pair](#reusing-a-pair-of-hv-recipes) for one bending cycle and three drawing cycles. Remove the samples.
2. Leave one plate and one wire in the north HV Chest Buffer, one plate and two wires in the east one. Right-click a straight edge of the receiving chest's lid with the unbound Configuration Tool.
3. In the [combined review](images/m1ct-review.png), check both directions beside each ingredient. Each line shows how many will move and the remaining balance at that source. When a regular transfer already covers the saved pair it keeps priority. **Edit** changes the product targets. **Different materials** returns to individual stacks. Closing cancels.
4. Approve the five items together. Both machines stay idle. Within 600 server ticks, use the same tool slot on the center of the lid and [approve the machine load](images/m1ct-load.png). With GT power and automatic item output the collector below C receives one double copper plate and twelve fine copper wires.

Existing inlet stock counts once. In the [compact example](images/m1ct-compact.png), C holds a plate. A has two separate wires, B one plate and two wires. Only one plate and three wires move. One wire stays in B. The server uses the displayed source order and then slot order within each buffer. A changed quote requires a fresh review. The 64-item cap still applies. This route is for two distinct ingredients with a positive shortage on each line. If one is already covered, use [the existing single-material options](#combining-two-lots-at-a-shared-hv-inlet).

### Planning a batch from two buffers

Use [the same three HV squares](#collecting-two-materials-from-two-hv-buffers). For this example leave one steel plate and one single copper wire in inlet C. Stock buffer A to the north with four steel plates and buffer B to the east with six single copper wires.

1. With no controller selected, right-click a straight top edge of C using the Configuration Tool. M1x opens the planner for a single compatible pair. If there are multiple stacks, select one in each buffer and choose **By output**. Hover over a row to check its source coordinates. Switch machines if both assignments work.
2. Request **1 double steel plate** and **10 fine copper wires**. The Bender needs two plates. Three Wiremill cycles use three single wires and make twelve fine wires. Check the two surplus wires before choosing **Review transfer**. You can still edit without moving items.
3. Approve **Transfer 3**. Only one plate and two wires move. A keeps three plates and B keeps four wires. A fully supplied row costs zero. When both are covered, open the inlet directly.
4. With the tool in the same hotbar slot, right-click the center of C within 600 server ticks. Verify one bending cycle and three drawing cycles, then approve **Load 5 items into both machines**. Closing the window leaves the materials in C.

**Repeating a saved batch.** For M1y, first [save a personal pair](#reusing-a-pair-of-hv-recipes) at C with two plates and three single wires available. Use one bending cycle and three drawing cycles. Saving leaves the inputs untouched. On later runs with the same recipes and both buffers supplying the pair, the edge opens the saved transfer review directly. Check the two shortfalls, approve the transfer, open the center and approve the load. The preset stores cycles, so it quotes twelve fine wires. Choose **Manual transfer** for a different order.

The server checks both sources and the destination together. Changed permissions, quantities or recipes can cancel the whole transfer. A removed or replaced preset cannot authorize its previous batch. The next load proposal is single-use. Neither stage runs in the background. Use matching builds. The save format is unchanged.

### Combining two lots at a shared HV inlet

Use the [three HV squares](#collecting-two-materials-from-two-hv-buffers). Put **two single copper wires in each** of buffers A (north) and B (east). With the LV Configuration Tool unlinked, right-click a straight top edge of inlet C. Check the direction and debit for each buffer. Hover for coordinates.

**M1ab · Mixed buffers.** Leave two extra steel plates in another slot of A. You can now keep these plates in place for either example below. Select **Combine lots** to take wires from both sources, or **Different materials** to take two distinct materials. If more than one material can be combined, press **Combine lots** again to cycle through them. The planner uses the largest transferable stack of each matching material on each side. A saved pair opens directly in the combined view if only that mode can supply it. Changing views preserves the quantities you entered and moves nothing.

- **M1z · The second ingredient is already in C.** Set Bender C to 2 and Wiremill C to 1. Leave two steel plates in C. Ask for one double steel plate and ten fine copper wires. The planner rounds the latter to twelve. To repeat this batch, first [save the pair](#reusing-a-pair-of-hv-recipes) with two plates and three wires available at C, one bending cycle and three drawing cycles. Saving replaces your personal preset. On a later run with only the plates in C the edge opens the saved review.
- **M1aa · Both machines use the same material.** Set both selectors at C to 1. Start with only two single copper wires in C. Request three small copper springs and ten fine wires. The Bender will make four springs and the Wiremill twelve fine wires. They need five single wires together. The two in C count once.

In both examples, review and approve **three** wires. A supplies two, B supplies one and keeps one. The transfer uses the first source shown before drawing on the second. One stack in C must fit the total, up to 64. Closing here leaves the items in C and the machines idle. With the tool in the same slot, right-click the center of C within 600 server ticks. Review the cycles, input and EU. Edit or approve the load separately. Collect the two products below buffer C.

A changed balance, permission or recipe can invalidate the proposal. Reopen it to check current amounts. No automatic order runs. Use matching builds for these previews. No save conversion is required.

### Combining partial stacks in one HV buffer

M1ac lets one buffer supply a batch even when no single slot holds enough. Build just A and C from the [HV layout](#collecting-two-materials-from-two-hv-buffers). Allow extraction from A towards C. Set Bender C to circuit 2 and Wiremill C to 1. Leave the LV Configuration Tool unlinked.

1. [Save the pair](#reusing-a-pair-of-hv-recipes) at C once with two steel plates and three single copper wires available. Choose one bending cycle and three drawing cycles. Saving leaves the inputs in place.
2. For the repeat, leave the two plates in C. Put two single copper wires in slot 1 of buffer A and two more in slot 3. You can leave other items in slot 2.
3. Right-click **buffer A** with the tool. Check the saved proposal. The first slot supplies two wires and the third supplies one. Approve the transfer once. One wire remains in slot 3. Neither machine has started yet.
4. Within 600 server ticks, right-click the **center of the lid of C** with the tool in the same hotbar slot. Check the cycles and approve loading separately. Collect one double steel plate and twelve fine copper wires below buffer C.

For manual quantities, choose **Combine lots**. For example, set both circuits to 1, leave two wires in C and split four more across four slots of A. Request three small copper springs and ten fine copper wires. The machines make four and twelve respectively. Three more wires are needed. Use **Stack** to inspect each debit and the untouched fourth wire. Choose **Single stacks** to go back to individual transfers. Switching modes and editing move nothing.

The combined option appears when pooling matching plain stacks increases the transferable quantity. It uses accessible slots in order and respects the receiving stack limit and the 64-item batch cap. If a selected stack, required input, recipe or permission changes, reopen the proposal. Use matching builds. There is no automatic load or save conversion.

### Supplying an empty inlet from two split ingredients

M1ad handles a whole pair when the plates, the wires or both are split across slots. Use [the same two HV sections](#combining-partial-stacks-in-one-hv-buffer) with A feeding C and the LV Configuration Tool in normal mode. Set the receiving Bender to 2 and the Wiremill to 1.

1. For repeated orders, [save one bending and three drawing cycles](#reusing-a-pair-of-hv-recipes) at C with two steel plates and three single copper wires. Finish that batch and leave C empty.
2. In buffer A put one steel plate in each of slots 1 and 3 and two single copper wires in each of slots 2 and 4. Other items can stay in the buffer.
3. Right-click **buffer A** with the tool. Check the quantities beside both products. Both plates, two wires from slot 2 and one from slot 4 will move. Press **Transfer 5**. One wire stays in the buffer. Neither machine starts yet.
4. Right-click the **center of the lid of C** within 600 server ticks with the tool in the same slot. Check the 1 + 3 cycles and approve loading separately. Collect one double steel plate and twelve fine copper wires below buffer C.

Without a matching preset, choose **Combine lots** when a single pair of materials fits. Enter one double plate and ten fine wires. The Wiremill rounds up to twelve fine wires. Check the debits before approving the transfer. For more than two stacks of an ingredient, use **Stack** on its row to see the other slots. **Single stacks** returns to individual transfers.

The two ingredients must fit the empty inlet in two stacks with at most 64 items in total. GTIE checks the original slots and both recipes again. If the inlet fills, a quoted stack changes or access is lost, reopen the proposal. No partial delivery or automatic load is scheduled. Match client and server builds.

### Producing the missing ingredients of a saved HV pair

M1ae can plan a batch **before** transferring any items. Use [two adjacent HV sections](#collecting-two-materials-from-two-hv-buffers), A and C only. Keep the air below buffer A clear. It must have a single receiving section, with side extraction towards inlet C. Leave both inlets accessible. Give each machine GT power and enable automatic item output into its own buffer. The Configuration Tool must have no controller selected.

1. Set both selectors at A to 1. At C set the Bender to 2 and the Wiremill to 1. With two steel plates and three single copper wires in C, [save one bending and three drawing cycles](#reusing-a-pair-of-hv-recipes). Finish that batch and leave C empty. This is the only preset needed.
2. For the repeat, leave **one steel plate** in buffer A. Put two steel ingots and four copper ingots in the first two occupied slots of inlet A.
3. Without sneaking, right-click the center of the lid of **inlet A** with the LV Configuration Tool. Check the receiving coordinates. The review counts the matching items at buffer A and inlet C. It needs one more plate and three wires. One bending cycle takes one steel ingot. Two drawing cycles take two copper ingots and make four wires, one extra.
4. Confirm loading three ingots. Wait for the two GT machines. The buffer should now hold two plates and four single wires. The remaining ingots stay in A. **Edit** opens the ordinary load editor with the proposed counts. Replacing the personal preset there would replace the request at C.
5. Use the tool on buffer A to review and approve the transfer. Within 600 server ticks, right-click the center of the lid of C with the tool in the same hotbar slot and approve processing. The extra wire stays in A. Each step needs a separate decision.

The proposal is scoped to one producer, its own output buffer and the adjacent receiving inlet. The server checks the installed GT recipes, the player's access to both sections, available output space and complete cycles. If the stock covers one ingredient, [only the other machine](#making-only-the-missing-metal-for-a-saved-pair) needs a load. If it covers both, go straight to the buffer. Orders in progress and other producers are outside the count. If stock, permissions or the preset change, reopen the proposal. Use matching client and server builds.

### Comparing two HV production stages

With the [saved pair at C](#producing-the-missing-ingredients-of-a-saved-hv-pair), open inlet A and choose **Stages** in the [load review](images/m1bq-review.png). The [two bars](images/m1bq-stages.png) show where the production time goes before you commit any ingots.

1. **Materials** covers just the missing ingredients. With one plate in buffer A and an empty C, make one steel plate and four single copper wires. The machines work together for the first 14 ticks. The Wiremill needs 50 working ticks in all.
2. **Processing** covers the recipe saved at C. Bending takes 56 ticks, drawing takes 150. The second stage is longer. Allow 200 productive ticks and 49,280 EU across both stages. Startup, transfer, power interruptions and output waits add time.

If all three single wires are already in buffer A, [only the Bender runs at A](images/m1bq-single.png). The full job then needs 164 working ticks and 46,080 EU. If both machines at A will run, [Stage 1 details](images/m1bq-machines.png) shows their individual products and costs.

**Back** returns to the same load. Approve it, wait for delivery, use the tool on buffer A, choose the saved pair and [approve the transfer](images/m1bq-transfer.png). Within 600 server ticks, open inlet C with the same tool slot and [confirm processing](images/m1bq-processing.png). Collect one double steel plate and twelve fine copper wires below C. The preview reserves neither power nor space. Reopen it after changes.

### Checking the second HV section before loading

Open inlet A with the Configuration Tool for a [saved pair at C](#producing-the-missing-ingredients-of-a-saved-hv-pair). The [load review](images/m1br-review.png) shows the charge status of stage 2 alongside the cost of stage 1. Use **Stage 1 EU** to inspect your upstream machines or **Stage 2 EU** to check the receiving Bender and Wiremill. **Back** returns without loading anything.

Each bar counts whole cycles on that machine's current charge. GT checks the start reserve before every cycle. For one double steel plate and twelve fine copper wires at C, the Bender needs 21,504 EU and the Wiremill needs 19,200 EU. With [19,199 EU](images/m1br-wire.png), only two draws are covered. Extra charge in the Bender cannot pay for the third draw.

Charge the machine that lacks EU. If the required reserve exceeds its capacity, keep a powered GT cable connected. If [readings disappear](images/m1br-denied.png), check access, the selected recipes and the saved pair. Reopen the inlet after a change. Even [enough stored EU](images/m1br-exact.png) is a live estimate. The tool reserves nothing. Approve loading A, transferring the materials and loading C separately.

### Splitting a saved HV pair by stored charge

M1bs uses the [two adjacent sections](#producing-the-missing-ingredients-of-a-saved-hv-pair) with two separate stacks of ingots at A. This example assumes enough ingots for the entire order. For fewer ingots, see [partial supply](#running-a-saved-pair-with-fewer-ingots). Leave room in both buffers. Use matching builds and keep the tool in the same slot.

1. Set both selectors to 1 at A, and use 2 for the Bender and 1 for the Wiremill at C. With four steel plates and four single copper wires in C, [save **2 bending and 4 drawing cycles**](#reusing-a-pair-of-hv-recipes). Keep that preset and empty the inlet.
2. Put six steel ingots and three copper ingots in A. Leave one steel plate in buffer A. In the measured example each machine at A held 32,768 EU. The Bender and Wiremill at C held 21,504 EU and 12,800 EU respectively. Without more power C could run one bend and two draws. Right-click the center of the lid of A with the unbound Configuration Tool, choose [Stage 2 EU](images/m1bs-after.png), then **Fit to charge**.
3. Check [the smaller load](images/m1bs-portion.png). Each machine needs enough charge for its own starts and costs. A needs one steel ingot for the second plate and one copper ingot for two wires. The preview holds the quantities fixed. If [charge falls](images/m1bs-dropped.png), replenish it or go back and calculate again. Approve loading A.
4. After production, open buffer A, choose the **1 + 2** proposal and confirm the four items. Right-click the center of the lid of C and approve the two plates and two wires. Expect one double steel plate and eight fine copper wires in the collector.
5. Recharge C to the same levels and repeat for [the other half](images/m1bs-rest.png). A now needs two steel ingots and one copper ingot. Check the counts again if energy or stocks changed. The original 2 + 4 preset stays in place. There is no automatic queue or persistent balance.

The transfer suggestion lasts for the quoted productive time of A plus 600 world ticks. After transfer, open C within 600 ticks. A missed suggestion leaves the actual goods in place. Review the physical stocks and use the manual controls. A shared input stack or two entirely covered rows are outside this shortcut.

### Running a saved pair with fewer ingots

M1bt uses the same [two HV sections and saved 2 + 4 cycles](#splitting-a-saved-hv-pair-by-stored-charge). Keep the tool unbound and in the same slot. Each section must have room for its outputs. Power each machine independently. Match client and server builds.

1. Leave buffer A and inlet C clear of ingredients. Put **three steel ingots and one copper ingot** in inlet A. Right-click the center of its lid with the Configuration Tool.
2. Read the [full material requirements](images/m1bt-after.png). Four steel plates need four ingots. Four single copper wires need two ingots. You are one ingot short of each. Either add the missing ingots and reopen, or choose **Review part**. The small batch depends on both stocks and charge. **Edit** opens the manual controls.
3. Check the [actual load](images/m1bt-load.png). One bend and two draws at C need two steel plates and two single wires. Confirm loading two steel ingots and one copper ingot at A. With [a plate already in the buffer](images/m1bt-compact.png) only one steel ingot is needed.
4. When A finishes, right-click its buffer, choose **1 + 2** and [approve the transfer](images/m1bt-transfer.png). Right-click the center of C's lid and approve processing. Pick up one double steel plate and eight fine copper wires below C.

The saved counts remain at 2 + 4. Remaining cycles describe the difference from the current proposal. There is no running queue. Recheck the next order before accepting. This shortcut needs two distinct compatible input stacks, enough for at least one complete cycle per receiving machine after counting stored materials. The [transfer time limits](#splitting-a-saved-hv-pair-by-stored-charge) still apply.

### Supplying a saved pair directly at its own inlet

M1bx lets you skip the upstream section when you already carry both intermediate products. You need the [LV Configuration Tool](#content-001a) and just [one powered HV square](#d00-experimental-hv-section), called C here. Leave the tool without a selected controller. Match client and server builds.

1. Set the Bender selector to 2 and the Wiremill selector to 1. Both machines must automatically output to the same HV Chest Buffer. Leave room in its collector.
2. Stage two steel plates and four single copper wires in the single inlet chest. Right-click the center of the lid with the tool. [Save one bending cycle and four drawing cycles](#reusing-a-pair-of-hv-recipes). Use the samples for the first order or remove them.
3. For a repeat, carry the materials and use the tool on the empty inlet lid. With a smaller manual batch already possible, use a **side** of the chest for the refill. The center of the lid keeps the editor and the top edge still opens collection from adjacent buffers.
4. Check the [direct refill](images/m1bx-after.png). Each left bar shows inputs in this chest against the saved quantity. The right column shows the expected outputs and costs. Existing inputs reduce what moves from your bag. [Missing supplies](images/m1bx-blocked.png) block the entire deposit. Bring the missing items and reopen.
5. Approve the deposit. Both machines stay idle. Use the same tool slot and open the center of the same lid within 600 server ticks to [review and approve loading](images/m1bx-load.png). This suggestion lasts for one tool interaction. Later you can apply the saved preset manually. Collect one double steel plate and sixteen fine copper wires.

The inlet may be empty or contain at most one plain stack per input. For a common material use [a single stack](#feeding-two-machines-from-one-stack). Clear unrelated items or consolidate split chest stacks first. Matching bag stacks may be split. Reopen the review if the preset, matching inventory slots, permissions, machines or inlet change. The deposit never orders anything from ME.

### Feeding two machines from one stack

M1cb uses the [same HV square](#d00-experimental-hv-section) with both selectors set to **1**. Supply GT power and enable automatic item output to the common HV Chest Buffer. Use matching builds. Keep the [Configuration Tool](#content-001a) unbound.

1. Put five single copper wires in one slot of the inlet chest. Use the center of the lid. Save **2** bending cycles and **3** drawing cycles. Use the wires for the first order or take them out.
2. Carry single copper wire. Right-click the empty inlet lid. The [shared review](images/m1cb-after.png) shows one physical stock bar. The lower bar splits consumption between the Bender and the Wiremill. The two products and their costs are on the right. If four wires are available, [bring one more](images/m1cb-missing.png) and reopen.
3. Approve moving five wires. Open the same lid with the same tool slot within 600 server ticks. [Approve loading](images/m1cb-load.png) separately. The collector receives four small copper springs and twelve fine copper wires for 25,600 EU.

Keep shared material in one untagged chest stack. Split stacks in your bag are fine. You can still use [buffer transfers](#supplying-two-products-from-one-material).

### Increasing an order when the chest already has a batch

M1cc keeps the manual editor on the lid. Use an accessible **side** of the inlet for additional material. If a larger deposit fits, the [first option](images/m1cc-first.png) is the smallest whole batch count requiring a transfer. The maximum respects the carried stock, GT input and output capacities and free buffer slots. For an order already covered by the chest, [use the lid](images/m1cc-covered.png).

With seven single copper wires in the chest, one 2 + 3 batch is already covered. Choose **Plan** then **Plan by output**. Request [nine springs and thirty fine wires](images/m1cc-goal.png). Three batches will make twelve springs and 36 fine wires. Choose **Use batches**, review the [eight missing inputs](images/m1cc-after.png) and approve the deposit. Reopen the lid and approve loading fifteen wires. The two machines need 76,800 EU in total. The Wiremill needs continued power during the run. The saved 2 + 3 ratio stays unchanged.

### Planning repeat batches from local supplies

Choose **Plan** in the direct refill. M1by counts the items in the inlet and your bag once. The input that runs out first limits the number of complete orders. The bars compare available inputs to the requirement for **one more** batch. The right column and EU total cover only the complete batches. The calculation assumes output collection and sufficient power for each load. It does not reserve items, queue work or check future charging.

With [19 plates and 117 wires](images/m1by-batches.png), nine batches would make nine double plates and 144 fine wires for 423,936 EU. One plate and 81 wires would remain. Bring one more steel plate for batch ten. With [only three wires](images/m1by-zero.png), even the first batch needs one more wire. Use **Back** to return to the current batch selection. Reopen to refresh the snapshot.

### Loading several saved pairs at once

Use the [direct inlet](#supplying-a-saved-pair-directly-at-its-own-inlet). If it [already holds a full batch](#increasing-an-order-when-the-chest-already-has-a-batch), right-click the side. Match client and server builds. The first number in the heading is the selected batch count. The second is the largest single load supported by this quote. The inventory forecast under **Plan** may cover more batches across several loads.

1. Choose **+**, **−** or **Max** to change the number of whole batches. These controls appear when two or more fit. The server checks each input stack, both GT recipes and distinct output slots. Keep room in the output buffer and supply power to both machines.
2. For [two copies of a 1 + 4 preset](images/m1bz-after.png) the total requirement is four steel plates and eight single copper wires. Any inputs already in the chest count once. The deposit button shows how many items will leave your bag. Check the cost and output, then approve the deposit.
3. Use the same tool slot on the center of the lid within 600 ticks. Check the [2 + 8 load](images/m1bz-load.png) and approve it separately. The machines consume 94,208 EU and produce two double plates and 32 fine wires. The initial charge may be insufficient. GT needs further power during this run. The saved pair stays at 1 + 4.

### Sizing a direct refill on stored EU

M1cd adds a live **EU** button to the [direct refill](#supplying-a-saved-pair-directly-at-its-own-inlet). Use matching builds. Keep the LV Configuration Tool unbound and supply each machine individually. The two numbers show how many of the selected whole batches can finish on the current charge and how many you selected.

1. Set up the [shared 2 + 3 pair](#feeding-two-machines-from-one-stack) once. Empty the inlet and carry 15 single copper wires. Open the lid and choose **Max**. With 32,768 EU at each machine the [quote shows 1 / 3](images/m1cd-three.png).
2. Choose **EU**. The [left bars](images/m1cd-power.png) show the independent limits for bending and drawing. The amounts show stored EU against the requirement for the entire selection, including GT's last start threshold. The Wiremill needs 57,600 EU for all nine draws. A cable would have to keep supplying it. On stored charge alone, one whole pair yields four small springs and twelve fine wires. Eight springs and 24 fine wires remain outside this order.
3. Choose **Use batches on charge**. Check the [reduced deposit](images/m1cd-one.png) and approve moving five wires. Reopen the same lid with the same tool slot within 600 ticks and [approve loading](images/m1cd-load.png) separately. Only the approved load consumes power. The original preset remains unchanged.

A charge drop blocks the [deposit](images/m1cd-dropped.png) or [loading](images/m1cd-wait.png) of the protected pair. Recharge and review again. Deposited inputs remain in the chest. [Unavailable readings](images/m1cd-unknown.png) require a check of access and the saved preset. A [known shortage](images/m1cd-short.png) shows the actual gap. If the smaller order fits entirely in the chest, open the lid for a normal load. **Manual mode** returns to ordinary planning for continuous power. There is no reservation or automatic follow-up.

### Calculating batches from requested outputs

Choose **Plan** then **Plan by output** at the direct inlet. Fill one or both product targets on the right. Each is a minimum number of new items, up to 9,999. A blank or zero leaves that product unconstrained. Both machines keep the saved ratio, so the other product can still be made. The larger requirement determines the batch count. Check both surpluses, material totals and EU before choosing **Use batches**.

- [Fifty fine wires](images/m1ca-goal.png) require four batches of sixteen. This also produces four double plates. With one steel plate already in the inlet, the [deposit review](images/m1ca-partial.png) calls for seven more plates and sixteen wires. **Use batches** only changes the review. Approve the deposit and machine load separately.
- [Five double plates](images/m1ca-limit.png) would require eighty fine wires of output space. One stack fits 64. Reduce the target and plan the remainder after collection.
- [Five double plates and 150 fine wires](images/m1ca-shopping.png) require ten whole batches, twenty plates and forty wires. With seventeen plates on hand, bring three more and reopen. A plan above the single-load limit remains a shopping list. Nothing is reserved or queued.

### Refilling a depleted HV inlet from inventory

M1bu starts with [two adjacent HV sections](#producing-the-missing-ingredients-of-a-saved-hv-pair) and no controller selected on the Configuration Tool. Match client and server builds. The refill uses the receiving section's saved request. It works without a previous order at the producer.

1. Use selector 1 on both machines at A. Set the Bender at C to 2 and its Wiremill to 1. Put two steel plates and four single copper wires in C. [Save one bend and four draws](#reusing-a-pair-of-hv-recipes) there. Clear C and leave room in both buffers.
2. Leave **one steel ingot and no copper** in the inlet at A. Carry one steel ingot and two copper ingots. Right-click the center of the inlet lid without sneaking. If the remaining stack supports a manual split, use a side of the chest for the refill and the lid for the split.
3. Check the [missing products and ingots](images/m1bu-after.png). Existing plates and wires in buffer A and inlet C count first. The right column shows the ingots to move, the inlet stock, the amount in your inventory and any shortage. If you [lack an ingot](images/m1bu-missing.png), get it and reopen. Confirm the deposit of three ingots. All four machines stay idle.
4. Right-click the lid again and [approve loading A](images/m1bu-load.png). Both machines use the physical contents of the chest. After production, right-click buffer A, select **1 + 4** and approve the transfer. Within 600 server ticks of the transfer, open C with the tool in the same slot and confirm the load. The collector below C receives one double steel plate and sixteen fine copper wires.

The refill supports an empty inlet or one plain stack. The tool can cover either or both shortages with [different ingots](#making-only-the-missing-metal-for-a-saved-pair) or [one common ingot](#refilling-two-hv-recipes-from-one-kind-of-ingot). The installed plate and single-wire recipes must match. The tool excludes tagged substitutes, split stacks of the same ingot in the chest and ambiguous destinations. When two input stacks are present, use the [two-stack refill](#completing-two-staged-hv-inputs-from-inventory). Changed stock or equipment requires a fresh review. No background transfer or automatic order runs.

### Making only the missing metal for a saved pair

M1cg uses the [two HV sections](#producing-the-missing-ingredients-of-a-saved-hv-pair) and the LV Configuration Tool with no controller selected. Match client and server versions. Build under a roof to protect exposed GT machines from rain. Keep the output of each powered machine pointed at its own HV Chest Buffer with automatic item output enabled. Allow side extraction from buffer A towards inlet C. Leave air under buffer A and place a collector below buffer C.

1. Set both selectors at A to 1. At C set the Bender to 2 and the Wiremill to 1. Put two steel plates and three single copper wires in C and [save 1 + 3 cycles](#reusing-a-pair-of-hv-recipes). Finish the order or remove the samples.
2. For the repeat, leave two steel plates in buffer A and both inlets empty. Carry two copper ingots. Right-click the center of the lid of A with the tool. The [review](images/m1cg-refill.png) counts the plates, shows three missing wires and prices two drawing cycles. Confirm moving the two copper ingots. Both machines stay idle.
3. Reopen the lid and [approve loading the Wiremill](images/m1cg-load.png). When the four single wires reach buffer A, use the tool on the buffer, select **1 + 3** and [transfer two plates and three wires](images/m1cg-transfer.png). The extra wire stays at A.
4. Within 600 server ticks of the transfer, open the center of C's lid with the tool in the same hotbar slot and [approve processing](images/m1cg-processing.png). Collect a double steel plate and twelve fine copper wires.

For the reverse case, leave three wires in buffer A and one steel ingot in inlet A. The [shortage](images/m1cg-missing.png) is one steel ingot. Bring it, reopen and [confirm the top-up](images/m1cg-steel.png). Reopen to [load only the Bender](images/m1cg-press.png). If an existing stack offers a manual split on the lid, use a side of A for the refill. The server checks the saved recipes, stock and access again on approval. Reopen after changes.

### Checking both sections before moving ingots

M1ch adds **EU** to the inventory refill for a saved downstream order. Open it before moving anything, including when an ingot is missing. Section 1 is A, section 2 is C. The [total](images/m1ch-ready.png) covers the missing production at A and the whole requested processing at C. The four rows show which cycles the individual GT machines can fund from stored charge. An idle machine costs zero. The charge needed to start every cycle can exceed the energy consumed. For example, the Wiremill at A spends 3,200 EU on two cycles. To run on stored power alone it needs 5,696 EU at the outset, so it still has 4,096 EU after the first cycle. No charge or item is reserved.

A [one EU gap](images/m1ch-gap.png) at C leaves its Wiremill one cycle short. Supply GT power and watch the [balance recover](images/m1ch-recharged.png). Use **Back** to return to the same review. Reopen if readings become unavailable. The projection uses the reviewed counts. The server rechecks the materials on approval. A supply of power through a cable can sustain longer runs.

### Preparing several saved orders in one upstream run

M1ci and M1cj use the same [two HV sections](#producing-the-missing-ingredients-of-a-saved-hv-pair). Match the client and server builds. Use the LV Configuration Tool in normal mode, with no controller selected. Keep the powered Benders and Wiremills under cover, with automatic output into their own HV Chest Buffers. Leave air under buffer A, allow side extraction towards the single inlet C and put a collector under buffer C.

**Set up once.** Set both selectors at A to 1. At C set the Bender to 2 and the Wiremill to 1. Put two steel plates and three single copper wires in C. [Save 1 + 3 cycles](#reusing-a-pair-of-hv-recipes). Finish or remove the samples. The saved quantity is for one order.

**Repeat twice.** Start with two steel plates and no copper wires in buffer A, both inlets empty and two steel plus three copper ingots in your inventory.

1. Right-click the center of the lid of A with the tool. Select **Multiple batches** on the [refill screen](images/m1cj-open.png). Check [two orders](images/m1cj-refill.png) and confirm moving five ingots. They go into the chest. Both machines stay idle. Skip this step if those ingots are already in A.
2. Reopen A. Choose **Multiple batches** on the [load screen](images/m1ci-open.png) and check the count again. The four plates and six wires needed for both orders include the two plates already in the buffer. [Approve loading five ingots](images/m1ci-load.png). One run at A makes the two missing plates and all six single wires. Wait for them to reach the buffer.
3. Open buffer A, choose the original **1 + 3** and [approve the transfer](images/m1ci-transfer.png). Within 600 server ticks use the tool in the same hotbar slot on the center of the lid of C. Approve processing. After C finishes, repeat this step for the [second order](images/m1ci-second.png). Collect two double steel plates and 24 fine copper wires in total.

**Other counts.** The separate reviews start at two. Use **+**, **−** or **Max** when more fit. Recheck the count at both steps. For example, with one steel ingot in A, three more and five copper ingots in inventory, [deposit eight](images/m1cj-max.png) and [load nine](images/m1ci-max.png) for three orders. The Wiremill makes ten wires. One stays in A after the third transfer.

The tool multiplies the requested products, counts matching stock in buffer A and inlet C once, then rounds the shortage to whole GT cycles. Each product total is limited to 64. The server checks the recipes, slots, capacity, stock, access and original preset again. A grouped deposit needs an eligible refill for one order, zero or one occupied inlet slot and enough material for the selected orders. You can open the estimate even when short of ingots. See [one common ingot](#sharing-one-ingot-stack-across-several-orders) and [planning before restocking](#checking-missing-ingots-before-a-grouped-refill). If the option is absent, check the inputs and output space or use the ordinary single-order review. Supply power separately. Neither review reserves items, changes the preset or schedules a later transfer.

### Transferring several saved HV orders together

M1co finishes the transfer step after [producing several orders](#extending-a-funded-hv-order). With four copper plates and six single copper wires at A, you can now move both orders and approve two bending and six wire drawing cycles at C.

1. Use the unbound Configuration Tool on **buffer A** with one receiving section. With enough stock and output room for at least two orders, [choose a preset or several batches](images/m1co-choice.png). The preset starts at one and **Multiple batches** starts at two. One accessible stack per material in this buffer must supply the two different inputs. Keep space for the finished goods in the receiving HV buffer.
2. [Review both balances](images/m1co-transfer.png). Solid fill shows the input already in C. Stripes show the proposed addition. Check the destination coordinates, the two material amounts, receiving cycles and EU cost. Use **+**, **−** or **Max** to change the number of orders. The limit accounts for existing stock, output room and the 64-item transfer cap. **Back** leaves both inventories intact.
3. Approve the transfer. The ingots and machines at A are left alone. The two materials now wait in C. Keep the same hotbar slot and open the center of C's lid within 600 server ticks. [Review and approve loading separately](images/m1co-processing.png). Keep the machines powered. A double copper plate and twelve fine copper wires per order go to C's output. The saved preset still requests one order.

No queue runs in the background. If the load suggestion expires, use C's normal controls. If access, the preset or inventory changes before approval, reopen the buffer to get a new quote. Mixed-source, shared-input and charge-limited partial transfers keep their existing paths.

### Extending a funded HV order

M1cm uses the [two HV sections and 1 + 3 copper preset](#sharing-one-ingot-stack-across-several-orders). Start with four copper ingots in the single inlet chest at A, three in your inventory, no copper products in buffer A and an empty inlet at C.

1. Right-click **the side of A's inlet** with the unbound Configuration Tool. The [refill](images/m1cm-extra.png) opens on the first order count that needs more ingots. Check the four already staged and approve adding three for two orders. The four machines stay idle. A stack of seven already covers two orders, so the next refill starts at three orders and needs four more ingots.
2. Right-click **the center of the lid** to use the staged stock. The lid still offers [one order](images/m1cm-lid.png). Choose **Multiple batches**, check [four bending and three drawing cycles](images/m1cm-load.png) and approve the load. Wait for four plates and six wires.
3. [Transfer both orders together](#transferring-several-saved-hv-orders-together) or keep single approvals. For each single order, open buffer A, choose **1 + 3**, approve the [transfer](images/m1cm-transfer.png) and open C within 600 server ticks to [approve processing](images/m1cm-receiver.png). Supply power throughout. Collect two double copper plates and 24 fine copper wires.

A shared refill needs one plain stack and a preset that still needs both products for its first order. If one plate and one wire are in buffer A and six ingots are staged, three orders need another three ingots. With only two in your bag the [review](images/m1cm-short.png) shows one missing. Bring it and reopen the side. If the group cannot fit a stack, use the lid to process a smaller quantity.

### Checking power for the whole series

M1cn adds **EU** to both the grouped refill and grouped machine load. Open it after selecting the order count. [Stage 1](images/m1cn-two.png) covers only the missing products. Stage 2 covers every requested order. Each row compares the machine's own charge to the reserve needed through its final start and shows how many cycles that charge funds. The bottom line totals recipe consumption. Startup reserves can exceed consumption.

For two copper orders, 32,768 EU in each machine covers both machines at A. At C the Bender still needs 15,616 EU and the Wiremill needs 5,632 EU. Supply GT power during processing when the required reserve exceeds tank capacity. You can also check [three orders](images/m1cn-three.png) before finding the last ingot and [check again before loading](images/m1cn-load.png). **Back** keeps the selected quantity. Viewing EU spends nothing and schedules no work.

### Sharing one ingot stack across several orders

Build [two adjacent HV sections](#producing-the-missing-ingredients-of-a-saved-hv-pair) in one chunk. Power all four machines. Use the LV Configuration Tool with no controller selected. Keep the GT machines under cover. Set the Bender and Wiremill selectors to 1 and 1 at A, 2 and 1 at C. Enable automatic output to each section's HV Chest Buffer. Allow extraction from buffer A towards inlet C. Leave air under A's buffer and put a collector under C's buffer.

**Set up once.** Use two copper plates and three single copper wires in C to [save one bending and three drawing cycles](#reusing-a-pair-of-hv-recipes). Saving replaces your previous personal preset. Remove the samples. Keep the tool in the same hotbar slot.

1. With both inlets empty and no intermediate stock, carry seven copper ingots. Right-click the center of the lid of A. Choose **Multiple batches** on the [refill screen](images/m1ck-open.png). Check [the combined split](images/m1ck-group.png) and approve the deposit. The two orders need four plates and six single wires. The Bender needs four ingots and the Wiremill needs three. The machines stay idle.
2. Reopen A, select **Multiple batches** again and [approve loading seven](images/m1ck-load.png). Wait for all ten intermediates in buffer A. The saved order at C is unchanged.
3. [Transfer both orders together](#transferring-several-saved-hv-orders-together) or use the tool on buffer A, select **1 + 3** and [transfer two plates and three wires](images/m1ck-transfer.png). Open the center of C's lid within 600 server ticks and approve processing. For single transfers, wait for C to finish and repeat this step for the second order. Collect two double copper plates and 24 fine copper wires.

M1ck uses one empty inlet or one plain stack of matching ingots. For a shared refill, the original order must need both products. If the lid shows a manual split, use the side to check a refill. If the chest already holds enough for the first order, use the lid to load it or the [side to extend the order](#extending-a-funded-hv-order).

### Checking missing ingots before a grouped refill

M1cl allows **+** and **−** in the refill review even when the selected number of orders exceeds available materials. When at least two orders fit, **Max** shows the largest batch count the server offered when you opened the inlet. Select it to return to an available quantity. Each item total must fit one stack. If the inputs are present but transfer is blocked, check output space and clear the cursor. Reopen after changing stock.

For three copper orders with one plate and one wire in buffer A, one ingot in A's chest and seven in your inventory, select **Multiple batches** then **+**. The [shopping list](images/m1cl-shortage.png) shows five bending and four drawing cycles, nine ingots in total and one still missing. No transfer is available. Get one more ingot, reopen A and choose **Multiple batches** then **Max 3**. [Move eight](images/m1cl-refill.png) to the original stack, then reopen A and select **Multiple batches** and **Max** to [load nine](images/m1cl-load.png). Approve each transfer and each receiving load as above. The same review lists both shortages separately when the recipes need different ingots.

### Refilling two HV recipes from one kind of ingot

M1ce uses the [same two HV sections](#producing-the-missing-ingredients-of-a-saved-hv-pair). Use matching builds and an unbound [Configuration Tool](#content-001a). Enable item output to each section's own HV Chest Buffer. Buffer A needs side extraction towards inlet C and empty space below. Put the collector below buffer C.

1. Set the Bender and Wiremill selectors to **1 / 1** at A and **2 / 1** at C. At C put two copper plates and three single copper wires into the inlet. Right-click the center of its lid with the tool and [save **1 + 3** cycles](#reusing-a-pair-of-hv-recipes). This replaces any previous personal preset. Finish that order or remove the samples.
2. Carry four copper ingots. With both inlets empty and no intermediate stock, right-click the center of inlet A's lid with the tool. The [review](images/m1ce-refill.png) counts finished stock in buffer A and inlet C first. Two ingots make two plates. Two more make four wires, one extra.
3. Confirm moving four ingots to A. The machines stay idle. Reopen the lid and [approve loading A](images/m1ce-load.png). Wait for its machines to finish.
4. Use the tool on buffer A, select the saved **1 + 3** and [approve the transfer](images/m1ce-transfer.png). One single copper wire stays in A. Within 600 server ticks open the center of C's lid with the tool in the same slot. [Approve loading C](images/m1ce-processing.png) to make a double copper plate and twelve fine copper wires.

M1cf also handles **one missing product** when both recipes use the same ingot. For example, leave three finished single copper wires in buffer A and one copper ingot at inlet A. The [shortage](images/m1cf-missing.png) now amounts to one ingot. Bring it, reopen and [approve that ingot](images/m1cf-refill.png). Reopen the inlet to [load the Bender alone](images/m1cf-load.png). The Wiremill stays idle. Transfer the two plates and the three existing wires, then approve C as above.

One plain matching stack in A reduces the deposit. If the stack already supports a smaller manual split, use the side for refill and the lid for the editor. A changed order, inventory or access requires another review. No order continues on its own.

### Completing two staged HV inputs from inventory

M1bv adds the full refill to the [partial batch review](#running-a-saved-pair-with-fewer-ingots). Use matching builds. The Configuration Tool must have no controller selected. For an empty chest or a single input see [M1bu](#refilling-a-depleted-hv-inlet-from-inventory).

1. Set up [two adjacent powered HV sections](#producing-the-missing-ingredients-of-a-saved-hv-pair) with automatic output to their respective buffers. At A set both selectors to 1. At C use 2 on the Bender and 1 on the Wiremill. At C [save one bend and four draws](#reusing-a-pair-of-hv-recipes) with two steel plates and four single copper wires. Clear the inlet at C.
2. Leave one steel ingot and one copper ingot in the single inlet chest at A. Carry one more of each. Right-click the center of the lid with the tool. The [full batch review](images/m1bv-after.png) lists the two raw deficits, bag counts and intermediate products. One steel ingot alone cannot supply the two plates for a bend at C.
3. Approve moving **two ingots to the chest**. No machine starts. Reopen A and [approve loading](images/m1bv-load.png). After production, open buffer A, choose **1 + 4** and approve transfer. Within 600 ticks open C with the tool in the same slot and approve processing. Collect one double steel plate and sixteen fine copper wires below C.
4. With one plate already in buffer A, only [one more copper ingot](images/m1bv-compact.png) is needed. If it is [missing from the bag](images/m1bv-missing.png), bring it and reopen or [review the smaller batch](images/m1bv-portion.png) on the available stock and charge. Edit still opens the manual controls.

The refill requires exactly two distinct plain input stacks with usable recipes at A and one receiving section with a valid saved pair. Existing items in buffer A and inlet C count toward that request. The tool adds only the deficit rounded to whole recipe cycles and leaves surplus in place. Changed inputs, matching bag stacks, access or receiving demand invalidate the quote. Closing the window deposits nothing.

### Checking full power before refilling

M1bw adds an **EU** button to the two-stack shortage window. Inspect the [four machine readings](images/m1bw-ready.png) before committing either metal. The first two bars cover production at A after counting existing plates and wires. The next two cover the entire saved request at C. Each row shows funded cycles and the machine's own charge against its minimum starting balance for all cycles without incoming power.

- With one plate already in A and the same 1 + 4 preset, the [receiving Wiremill](images/m1bw-gap.png) at 25,599 EU can finish only three draws on stored charge. Supply one more EU to that machine to cover all four. Another machine's reserve cannot help.
- Keep a GT cable powered when the required balance exceeds capacity. If readings are missing, check access and reopen. The total is the expected recipe consumption. Startup reserves can make the required balance higher.
- **Back** restores the same review. This estimate reserves nothing. Check the actual chest and approve loading separately after the deposit.

### Producing just one missing ingredient

M1af uses the [same two HV sections and saved pair](#producing-the-missing-ingredients-of-a-saved-hv-pair). Keep both machines ready at A, with both input stacks and room in the buffer. The tool checks the two recipes before it offers to skip a machine. No new item or additional preset is needed.

1. At C save one bending cycle and three drawing cycles for two steel plates and three single copper wires. Finish that batch. Put **one plate in C and one in buffer A**. Leave both locations free of copper wires.
2. Put two steel ingots and four copper ingots in the first two occupied slots of inlet A. With no controller selected, right-click the center of its lid with the LV Configuration Tool.
3. Check the destination, the two plates already available and the idle Bender. The Wiremill needs two copper ingots to make four wires, one more than requested. Approve the Wiremill once. Both steel ingots stay in A. The secondary button opens the regular two-machine editor if you want to produce both materials instead.
4. Transfer from buffer A and load at C separately. If either stock changes before the first approval, reopen the review. When the wires are already covered, the same tool can load only the Bender.

Both GT machines must still form a valid pair for this inlet shortcut. For one raw material see the next section. With both goals covered, no more production is suggested. Matching builds are required.

### Producing from one stack at the HV inlet

M1ag uses the [same two sections and personal preset](#producing-the-missing-ingredients-of-a-saved-hv-pair). You can leave out the raw material for a product already in stock. Keep both machines installed and accessible.

1. Save one bending and three drawing cycles at C. For the repeat, keep one steel plate in C and another in buffer A. Empty both locations of copper wires.
2. Put **only four copper ingots** in inlet A. Right-click the center of its lid with the unbound LV Configuration Tool. The top row counts steel plates, even though a Bender fed with copper could make copper plates.
3. Check the destination, two plates on hand and three missing wires. Confirm two cycles in the Wiremill. It uses two ingots and makes four single wires. Two ingots stay in A. The Bender stays idle.
4. Approve the transfer at buffer A and the downstream load at C separately. Keep the extra wire for a future job.

The reverse also works. With enough wire, one plate missing and just one steel ingot, the review offers one Bender cycle. When the stack can run both machines, the secondary button opens the manual split editor. You can always use the tool directly on a machine for an independent load. A changed quote requires fresh review. Use matching builds.

### Splitting one raw stack for a saved pair

M1ah handles two missing ingredients that come from the **same material**. Use the [two powered HV sections A and C](#producing-the-missing-ingredients-of-a-saved-hv-pair) and the LV Configuration Tool with no controller selected. Keep one route from buffer A to inlet C. Set the Bender and Wiremill selectors to 1 and 1 at A, 2 and 1 at C.

1. Put two copper plates and three single copper wires in C. Open its inlet and [save a personal preset](#reusing-a-pair-of-hv-recipes) for one bending cycle and three drawing cycles. Finish the batch and let the machines empty. The preset stays at C.
2. For a repeat with no plates or wire left at either location, put six copper ingots in **one stack** in inlet A. Right-click the center of its lid with the tool.
3. Check the two stock rows. The Bender needs two ingots for two plates. The Wiremill needs two ingots for four wires, one more than required. The footer gives the destination, remaining ingots and total EU. To change the split, choose **Edit**. The editor starts with the two shortages and the rounded cycle counts.
4. Approve the load once. Two ingots stay in A. Wait for GT to output to buffer A. Review the transfer and the load at C separately. Closing the review or opening the editor starts nothing.

Already have a plate at C and a wire in buffer A? Put two ingots in A. One goes to each machine. With three ingots and no finished stock, the four-ingot proposal is unavailable. You can still choose a smaller manual batch. When a proposal goes stale, reopen the inlet. This is a local check of buffer A and inlet C. It excludes work in progress and other inventories. Use matching builds.

### Setting two stock totals without a saved batch

M1ai uses only A and C in the [HV layout](#collecting-two-materials-from-two-hv-buffers), with no personal preset. Use two single chests, four GT-powered machines and two downward-facing HV Chest Buffers. Enable automatic item output to each section’s own buffer. Set the Bender and Wiremill selectors to 1 and 1 at A, 2 and 1 at C. Leave air below buffer A, allow side extraction toward inlet C and put a collector below buffer C. This local calculation does not need a controller or an ME system. It only loads machines in A.

1. Put six copper ingots in one stack in the single inlet chest A. Leave one copper plate in inlet C and one single copper wire in buffer A.
2. With no controller selected, right-click the center of the lid of A with the LV Configuration Tool. **Stock targets** shows both counts. Enter **3** plates and **4** wires as desired totals. Each target accepts 1–64 items. You need no sample batch at C.
3. Choose **Review load**. The shortfalls are two plates and three wires. Two bending cycles and two drawing cycles use four ingots. Expect one extra wire and two unused ingots. Choose **Edit** to change the targets or approve the load once.
4. Wait for GT to output the two plates and four wires. Across the two locations there are now three plates and five wires. To move the products or start the next section, review and confirm those steps separately.

A covered target leaves its machine idle. If both targets are met, loading is disabled. When both machines can run together, choose **By cycles** to set exact cycles, swap inputs or save a recipe pair. Closing discards unconfirmed edits. You can [reuse the last confirmed targets](#repeating-the-last-two-stock-targets) during this session. No materials are reserved. A changed count or lost access requires a fresh review.

The planner uses the opening assignment and two different products. Both machines must be ready, with enough space to quote at least one cycle each. Use one unambiguous receiving section. Keep its inlet empty or use one plain stack per matching product. Other items there, inaccessible matching stock or multiple receiving branches prevent a stock review. Ordinary controls remain available for a feasible pair. Work in progress, other buffers and ME stock are excluded.

### Repeating the last two stock targets

M1aj recalls one pair of totals per player for the current session. It uses the [same A and C sections](#setting-two-stock-totals-without-a-saved-batch). Start with **ten** copper ingots at A, one plate in C and one single copper wire in buffer A. Keep both machines ready and the personal preset empty.

1. Open A with the LV Configuration Tool. Set three plates and four wires, review and approve once. Wait for two new plates and four wires. Six ingots remain.
2. Take those two plates and four wires out of buffer A. Reopen A. **Last targets** shows the original goals against current stock. Check that the two machines need four ingots in total and approve the new load once.
3. Alternatively, take only two wires after the first run. Three plates and three wires remain across both locations. The review now needs only one ingot for two wires. **Edit** brings back both numbers for correction.

If both goals are met or the material cannot cover the full shortfall, the targets stay editable and approval is disabled. Both recipes must still match. For a pair using different materials, [one input can suffice](#repeating-a-two-material-order-with-one-input-left) when stock covers the other product. A fresh session, a replaced chest or machine, or a different recipe cannot reuse the suggestion. A new confirmed pair replaces the previous one. Saving a personal recipe pair clears the suggestion. Unconfirmed edits have no effect. Transfer and downstream production remain separate decisions.

### Using the last ingot for one product

M1ak can quote the Bender and Wiremill separately when they share a single stack that cannot pay for both. Neither machine starts on opening. Use the same layout without a saved pair. Put **five** copper ingots in A. Place the first order for three plates and four wires as above. One ingot remains.

- Take two wires. With three plates and three wires in stock, reopen A. Review one Wiremill cycle and approve it. The last ingot makes two wires for 1,600 EU. The Bender stays idle.
- Alternatively, take one plate and two wires. Both products are now short. Add another ingot and reopen A to meet both goals, or lower the wire target to three and review again. Confirming the revised order spends the last ingot and 5,760 EU on one plate.

Both machines must accept the shared input individually and produce different items. Only one shortage can be filled, in full. The cycle split and preset controls return when a joint load is possible. Changing the stock after opening invalidates the quote.

### Repeating a two-material order with one input left

M1al keeps the original product names when one type of ingot runs out. Use the [same HV sections](#setting-two-stock-totals-without-a-saved-batch) and leave the personal preset empty. In the same session, the LV Configuration Tool can reopen a review for one machine at inlet A.

1. Put one steel ingot and six copper ingots in separate stacks in A. Put one steel plate in C. Start with no plates or wire in buffer A.
2. Open A, set targets of two steel plates and three single copper wires, check the materials and approve. Wait for GT to make one plate and four wires.
3. Take the four wires out of buffer A. Four copper ingots remain in A. With the tool, right-click the center of its lid. **Last targets** counts the two steel plates across the buffer and C. It shows a shortage of three wires and one extra wire from rounding.
4. Approve the two Wiremill cycles to use two ingots and 3,200 EU. The Bender stays idle. If the current stack offers its own order, **New order** opens those controls without spending anything. Moving products to C and loading C are separate decisions.

For the reverse case, start with two steel and two copper ingots. After the first order, take only the new plate. The four wires cover the wire target. Approving the repeat uses the last steel ingot for one plate.

The repeat requires exactly one remaining stack, one covered target and enough material and output space for the entire shortfall. Both machines must still match their original recipes and selectors. A changed inventory or lost access during review requires reopening. This suggestion expires at the end of the session.

### Checking materials at an empty HV inlet

M1am shows the materials for your last confirmed pair when **both input stacks have run out**. Use the [same two HV sections](#setting-two-stock-totals-without-a-saved-batch) with no personal preset and no controller selected. The suggestion lasts for this session. With [one material for both products](#refilling-a-shared-material), the two recipes use a single pool of ingots.

1. Put a steel plate in receiving chest C. Leave buffer A clear of plates and wire. Place **one steel ingot and two copper ingots** in separate stacks in A. Right-click the center of the lid with the LV Configuration Tool. Set targets of two steel plates and three single copper wires. Review and approve the load.
2. Wait for the machines to empty into buffer A, then take the new plate and four wires. Reopen the empty inlet A with the tool. The left rows count finished goods in buffer A and C. The right rows show the total input quantities, what you carry and what you still need to fetch. For this repeat bring one steel ingot and two copper ingots. The three missing wires require two cycles, leaving one extra wire.
3. With the full amount in your inventory and space for the output, choose [Move 3 items from inventory to chest](images/m1am-deposit.png) (M1an). This moves the required ingots to A and closes the list. The machines stay empty. You can also close the list and deposit the items manually.
4. Right-click A again with the tool. Check the [new quote](images/m1am-review.png) and approve the load separately. If one plate remains in buffer A and one in C, [only the two copper ingots](images/m1am-single.png) are needed.

If an ingredient is missing, the [list](images/m1am-compact.png) shows what to fetch. Bring the remainder and reopen A. Clear the cursor and check buffer space if the transfer is unavailable. The server checks the inventory and both sections again. A changed stack can invalidate the offer even when the total is the same. Reopen A for a fresh count.

The list is a snapshot. Reopen it after changing stocks. It counts plain matching items in your main inventory and hotbar. Armor, renamed items, cursor stacks, ME storage and work in progress are excluded. No items move and no EU is reserved on opening. Both machines, their selectors and the receiving chest must still match the previous order. Check space in the output buffer before loading. Moving products to C remains a separate step.

### Refilling a shared material

Use the [two HV sections A and C](#setting-two-stock-totals-without-a-saved-batch) with no saved pair or selected controller. Keep the same player and session. Build both squares in one chunk at the same height. The table looks north. Numbers are GT circuit settings.

| West | East |
| --- | --- |
| Single chest A | Wiremill A · 1 |
| Bender A · 1 | Chest Buffer A |
| Bender C · 2 | Single chest C |
| Chest Buffer C | Wiremill C · 1 |

Power the machines through GT. Enable automatic item output to each section's own buffer. Point both buffers down, leave air below A, allow side extraction towards C and put a collector below buffer C. Craft the [LV Configuration Tool](#content-001a) in the Assembler.

1. Put **one copper plate** in inlet C. Leave buffer A clear of both products. Place **three copper ingots** in one stack in A. With the LV Configuration Tool, right-click the center of the lid of A. Enter targets of **two copper plates and three single copper wires**. Review and approve.
2. Take the new plate and four wires from buffer A. Carry three copper ingots and open A with the tool. The [shared list](images/m1ao-after.png) adds the costs of one bending cycle and two drawing cycles. With two ingots in your bag you still need one. Fetch it and reopen A.
3. Choose **Move 3 items from inventory to chest**. The transfer leaves both machines empty. Reopen A to [review the actual load](images/m1ao-review.png) and confirm separately. The fourth wire is batch surplus. Moving products to C remains a separate step.

**Partial inlet.** Start with four ingots instead of three. After the same order and withdrawal, one ingot remains in A. Carry two more. The [refill screen](images/m1ap-after.png) now proposes only two. Both go into the original stack. [Edit](images/m1ap-edit.png) returns to the target fields without moving anything. If there is already enough material, the usual load review opens directly.

Use one plain matching stack for this refill. The planner never counts the same ingot twice. It cannot combine an oversized batch into one slot. If permissions, products, selectors, source stacks or the inlet change, reopen A and review the new figures. Match client and server builds.

### Collecting the last HV batch

Use the [two squares and LV Configuration Tool](#refilling-a-shared-material) above. Start with three copper ingots in A and one copper plate in C. Keep the tool in hand. Set totals of two plates and three single wires. Approve the load and wait for both machines to finish. Leave the inlet A empty.

1. Right-click the center of the lid of A again. [Finished batch](images/m1as-full.png) shows one new plate and four wires. The right column shows what will enter your inventory and what will remain in buffer A. The plate in C stays there.
2. **Take only** collects the output without using any ingots. With no exchange available, the pickup button shows the number of items. **Keep surplus** changes the preview to one plate and three wires. **Take all** restores the full preview.
3. To supply A separately, reopen it with the tool and approve the [material transfer](images/m1ar-deposit.png). Or [exchange both ways](#exchanging-output-for-the-next-batch) as you collect the output. In either case reopen A to [check the load](images/m1as-order.png) and approve it separately.

The offer belongs to the last confirmed two-product stock order of this session. Both products must be present in the expected amounts. The tool checks the increase over the original stock. It cannot tell identical items apart. It leaves the original quantities untouched. Keep your cursor clear and allow extraction on the side toward C. If space is tight, try **Keep surplus** or free inventory space and reopen. If you have already moved part of the batch or changed the setup, use the normal GT buffer. No automatic pickup or reorder.

### Exchanging output for the next batch

Use the [finished batch](#collecting-the-last-hv-batch) above. Bring the next ingredients in your inventory. The bottom row shows what will go into A. Check the two product rows and the materials before confirming.

| Copper ingots carried | Action | Into your inventory | Into A |
| --- | --- | --- | --- |
| 3 | [Take 5 and deposit 3](images/m1as-full.png) | 1 plate, 4 wires | 3 ingots |
| 2 | **Keep surplus**, then [Take 4 and deposit 2](images/m1as-exact.png) | 1 plate, 3 wires | 2 ingots |

With two ingots, taking all the products would leave you [one ingot short](images/m1at-short.png) for the repeat. Keeping one wire in the buffer removes one drawing cycle. Changing the preview moves nothing. The [mixed recipe](#checking-materials-at-an-empty-hv-inlet) counts steel and copper separately. A [full inventory](images/m1as-tight.png) works if spending the ingots makes enough space for both products. The exchange uses smaller stacks first.

If a product, ingredient or permission changes, reopen A to obtain a fresh quote. With no offer, check the missing materials, free space and the two machines. Only the separate load approval can start production. Match client and server versions.

### Collecting a batch with materials still in A

Use [sections A and C](#refilling-a-shared-material) in the same chunk. Keep the Configuration Tool in its normal mode, without a selected controller or a saved pair. The offer uses this session's last approved two-product targets. Leave the original plate in C, wait for both machines to finish and right-click the center of lid A. The review shows the new products in the buffer and credits the ingredients already in A.

| Trial | Start in A | Start in C | Targets | Left in A when ready |
| --- | --- | --- | --- | --- |
| Shared input | 4 copper ingots together | 1 copper plate | 2 copper plates and 3 single copper wires | 1 copper ingot |
| Separate inputs | 2 steel ingots and 3 copper ingots | 1 steel plate | 2 steel plates and 3 single copper wires | 1 steel ingot and 1 copper ingot |

- **Shared input.** Carry two copper ingots. [Take 5 and deposit 2](images/m1au-exchange.png) puts the new plate and four wires in your inventory. The two ingots join the one left in A. If you [lack one ingot](images/m1au-short.png), choose **Keep surplus**. [Take 4 and deposit 1](images/m1au-exact.png) leaves one wire in the buffer.
- **Separate inputs.** Carry one copper ingot. The [two rows](images/m1av-exchange.png) show the reserves for the press and the wiremill. Take five products and add just that ingot. Alternatively, **Keep surplus** leaves one wire and [the existing inputs suffice](images/m1av-covered.png). Choose **Take only** to leave A untouched.

Changing the preview moves nothing. Choose **Edit** for different targets. After a withdrawal, reopen A, check the new quantities and EU, then approve loading separately. If the stock changes, reopen for a fresh offer. Keep unrelated items out of A. If one ingredient has run out, [refill it in the original slot](#replacing-a-depleted-material). Use matching client and server builds.

### Replacing a depleted material

Use [HV sections A and C](#producing-the-missing-ingredients-of-a-saved-hv-pair) in one chunk, with only one route from buffer A to inlet C. Keep the space below buffer A clear. Set the Bender and Wiremill selectors to 1 and 1 at A, 2 and 1 at C. Stay in the same play session. Use the LV Configuration Tool without a saved pair or controller selection. For two steel plates and three single copper wires, leave a steel plate in C. Use separate stacks in A. Set the targets, review, approve and wait for the new plate and four wires in buffer A.

- **Collect and refill.** Start with two steel and two copper ingots in A. One steel ingot remains. Carry two copper ingots and right-click the center of lid A. Check the two reserves, then [take five and add two](images/m1aw-exchange.png). The copper goes back into its original empty slot. **Keep surplus** leaves a wire in the buffer and needs one less copper ingot. If the remaining stack supports a new pair, **Edit** still leads to its regular controls.
- **Refill later.** Start with one steel and three copper ingots instead. One copper ingot remains. [Collect the products](images/m1ax-pickup.png) without restocking. Reopen A. The left side shows each product shortage. The right side lists how many ingots to move, how many are already in A and how many to fetch. With only one copper in your bag, [fetch one steel](images/m1ax-short.png). Reopen A and [deposit one of each](images/m1ax-deposit.png). The original copper stays in place.
- **Start separately.** Reopen A to check the costs and confirm machine loading. If only one product is short and the remaining feed covers it, the single-machine review takes precedence.

The reminder uses the last approved order in this session. Leave the surviving stack in its original slot and keep unrelated items out of A. If you move it, put it back or supply the inputs manually. Changing a preview never moves materials.

### Monitoring a working HV section

Use the [LV Configuration Tool](#content-001a) and the [two HV squares](#refilling-a-shared-material) in one chunk. Keep the tool in normal mode with no controller or saved pair selected. To try this order, put one steel plate in C, two steel ingots and four copper ingots in separate stacks in A. Start with an empty product buffer. At A enter targets of two steel plates and seven single copper wires. Review and approve. One bending cycle produces a plate. Four drawing cycles produce eight wires.

**Check a stop.** While GT is processing, right-click the center of lid A with the tool. When there is no normal order or pickup to review, [the monitor](images/m1ay-running.png) shows both machines. Read the current cycle in ticks, the EU in each machine and the item counts in its input and output slots. A charging bar shows the energy needed for GT to check a recipe. An interrupted cycle requires power. For a waiting output, check automatic output and room in the buffer. The monitor never toggles either machine.

**Check physical stock.** Select **Last targets**. The [partial order](images/m1az-partial.png) counts only matching products in buffer A and inlet C. Items inside the machines are excluded. When both products arrive, the [same view](images/m1az-complete.png) shows two plates and eight wires, one wire over target. Hover a shortened name to read it in full. **Machines** returns to [the status view](images/m1ay-idle.png).

The targets belong to the last approved totals in this session. Keep one accessible route to the same receiving chest. If access or the route changes, check both sections and reopen A. After completion, close the monitor and reopen A for the [separate collection and refill step](#replacing-a-depleted-material). Carry four copper ingots to take all nine products and refill A. Open A once more to confirm the next load.

### Checking power before loading

Use the [two-section setup](#monitoring-a-working-hv-section). Before loading, check each machine in the [review](images/m1bi-review.png). **Add** shows how many EU the machine lacks. **Power needed** means even a full tank cannot cover the batch. Keep the cable powered or edit the quantities. If a reading expires, check access and reopen the inlet.

Select **EU reserve** for the [number of complete cycles and items](images/m1bj-budget.png) each machine can make with the charge it has now. Compare **Charge** with **Batch reserve**. GT checks the start limit before every cycle. Four cycles at 1,600 EU each consume 6,400 EU, but the Wiremill needs 4,096 EU left before the fourth start. With [8,895 EU](images/m1bj-limited.png) it can make six wires. At [8,896 EU](images/m1bj-exact.png) it can make eight.

The estimate assumes continuous operation, no other drain and room for the products. It excludes incoming power and retries. It never reserves EU or changes the load. **Back** returns to the same quantities. Confirm loading separately when ready. Use matching builds.

### Loading a batch on stored energy

Use the [two HV squares](#refilling-a-shared-material) in one chunk. Put two steel ingots and four copper ingots in separate stacks in A, one steel plate in C and no products in buffer A. With the LV Configuration Tool in normal mode and no selected controller or preset, right-click the center of lid A.

- **By cycles** opens the [manual editor](images/m1bk-start.png). Choose **Fit to charge** to [review a smaller batch](images/m1bk-fit.png). With 5,376 EU in the Bender and 8,895 EU in the Wiremill you can make one plate and six wires. The bars compare the proposed output with the requested batch. **Back** keeps your edits. Only **Load on stored EU** moves the four ingots. One of each remains in A.
- **For stock targets**, stay on the first screen. Enter three plates and seven wires. Choose **Review load**, [EU reserve](images/m1bl-review.png) and **Fit to charge**. Check the [projected stock](images/m1bl-part.png) including the plate already in C. Confirm the four ingots. Wait for both products to arrive and keep them in place. With 5,376 and 4,096 EU available, reopen A in the same session and [approve the two remaining ingots](images/m1bl-rest.png). The last drawing cycle produces two wires, so the result is three plates and eight wires. Collection is separate.

Each active machine needs enough charge for at least one cycle. If the [charge drops](images/m1bk-drop.png), restore power or go back and recalculate. The quantities on screen stay fixed. The usual load still works with incoming cable power. A partial load never queues the rest. Use matching builds.

### Collecting a split HV batch

**Two deliveries.** After [both loads](#loading-a-batch-on-stored-energy) finish, right-click A again. Check the [whole batch](images/m1bm-all.png). Confirm to take the two new plates and eight wires, or choose [Keep surplus](images/m1bm-exact.png) and confirm to leave one wire in the buffer. The plate in C stays there. Collection alone never starts a machine.

**When the steel runs out.** Start with one steel ingot and four copper ingots in A, one plate in C and an empty buffer. Set targets of two plates and seven wires. Use **EU reserve** and **Fit to charge** with 5,376 EU in the Bender and 4,096 EU in the Wiremill. Approve one cycle each and wait for delivery.

1. Reopen A. The [remaining order](images/m1bn-before.png) needs only copper. With 5,696 EU in the Wiremill, choose [EU reserve](images/m1bn-power.png) and **Fit to charge**. Check the [two drawing cycles](images/m1bn-fit.png) and approve. One ingot stays in A. If the [charge falls](images/m1bn-drop.png), supply power or go back and recalculate.
2. Wait for four more wires. Restore at least 4,096 EU and reopen A. Approve the [last ingot](images/m1bn-left.png) separately.
3. After delivery, reopen A to [take one plate and eight wires](images/m1bn-pickup.png) together.

Keep the same session, machines, recipes, receiving chest and targets. Leave earlier products in place. GTIE checks the expected counts in buffer A and chest C at each step. It cannot distinguish identical items swapped in equal quantities. If the quantities no longer match, check the physical stock before continuing. No pending load or pickup is saved. Use matching builds.

### Comparing HV production time

Use the [two HV sections](#refilling-a-shared-material) and a Configuration Tool without a selected controller or saved pair. With one steel plate in C and an empty product buffer, put two steel ingots and four copper ingots in A. Right-click the center of lid A. Set stock targets of two plates and seven wires, then choose **Review load**.

**Which machine takes longer?** Choose **Work** in the [paired review](images/m1bo-order.png). The [Bender needs 14 working ticks](images/m1bo-work.png). The Wiremill needs four cycles at 25 ticks each. Both can work at once, so allow 100 working ticks. The Bender finishes 86 working ticks earlier if both start together. Startup, power interruptions and output waits can delay delivery. **Back** preserves the original order. When reviewing a [load on stored EU](#loading-a-batch-on-stored-energy), **Work** compares only the [cycles selected for that load](images/m1bo-part.png).

**Fit a shorter run.** Return to the stock fields and choose **By cycles**. In the [manual editor](images/m1bp-before.png), start with two bends and four draws. Choose **Work** and enter a limit in ticks. [24 ticks](images/m1bp-low.png) cannot cover the first drawing cycle. [25 ticks](images/m1bp-fit.png) allow one bend and one draw. Only whole cycles count. The preview can shorten either load, never enlarge it.

- **Back** discards the limit and keeps the edits.
- **To editor** replaces both cycle counts and clears the manual output targets. Check the [revised quantities and EU](images/m1bp-after.png). Confirm loading separately. The two machines will use one ingot each for one plate and two wires, leaving one steel ingot and three copper ingots in A.

The limit applies only to this calculation. It never shuts a machine down, reserves power or schedules a second load.

### Checking cycle output and stored energy

Open the [section monitor](#monitoring-a-working-hv-section) with the LV Configuration Tool while a machine is working. The machine view works with just one HV square. You do not need a previous order or a second chest to inspect a cycle.

- **Per cycle** shows the product GregTech has already selected and the quantity for this cycle. Hover the row for the full name. **Needs** shows the machine's recipe rate after overclocking. A stopped machine can still have a pending product and a power requirement. The rate does not measure live consumption. An unsupported stack or missing rate stays unknown.
- **EU reserve** compares each machine's own charge with what it needs. Before a recipe starts, the GT check threshold is the charge required to check the recipe. During a cycle, the remaining cost is the rate times the productive ticks left. If GT resets progress after a failed debit, the whole cycle must be paid again. Supply power to the machine with a shortfall. The estimate excludes future cycles, the other machine and incoming power.
- After a power interruption, check **Ticks to retry** on the affected machine. The bar tracks the wait until GT tries to draw energy again. [Restore power](images/m1bh-low.png) if the machine lacks even one tick of charge. [Retry queued](images/m1bh-retry.png) means it can pay for the next productive tick. Check [EU reserve](images/m1bh-reserve.png) for the full cycle. A disabled machine needs to be enabled before the delay can advance.
- **Machines** returns to progress. **Last targets** still counts only accessible physical products. A pending result never increases stock. The monitor cannot load items, spend energy or approve an order.

Use matching client and server builds for the updated readings.

### Finding a blocked delivery

With the [section monitor](#monitoring-a-working-hv-section) open, choose **Output** to check both routes to the shared buffer. Each row shows the product, how many items fit and what to check next. Hover the row for the full item name.

- Enable automatic item output and point the machine output toward the HV Chest Buffer. Check the sided inventory rules if entry or extraction is blocked.
- If only part of the stack fits, make room for the rest. Leave the buffer output facing down. With the route open, wait for GregTech's next transfer. The monitor never reserves slots or moves items.
- If **both machines need the same space**, the numbers in [the warning](images/m1be-shared.png) apply to each product separately. For example, one free slot holds either one plate or eight wires. Free another slot that both machines can use. Check that [both routes are open](images/m1be-open.png) and wait for GT. Watch [Last targets](images/m1be-delivered.png) for actual receipt.
- With an empty output slot, [the blue line](images/m1bf-early.png) checks a known product in the current cycle. You can make room before the cycle finishes. A finished stack takes priority over that forecast. Check **EU reserve** as well if production has stopped.
- With a finished stack and room for it, [each row](images/m1bg-open.png) counts down to the next scheduled GT output check in machine ticks. GT checks every 600 ticks and can transfer earlier, for example after an inventory change. The [timer disappears](images/m1bg-early.png) when the stack leaves. A blocked route, a shared space warning or a preview alone has no countdown. The monitor samples both timers every five server ticks.
- **Last targets** keeps the stock bar and shortage based on the buffer and receiving chest. During production the blue counts distinguish matching items still in the output slots from those in the current cycles. **If delivered** shows the remaining shortage if both groups arrive. Raw inputs and later cycles are excluded. A question mark means a product could not be identified. If access to the receiving section changes, the projection disappears.

The tool cannot start a second load from this screen. Reopen the inlet and review the physical stock before approving another order.

### Reusing a pair of HV recipes

Use the [two-machine square](#d00-experimental-hv-section) and the LV Configuration Tool. M1k gives each player **one personal preset**. It records the inlet location, the two machine positions relative to the inlet, the recipes and the requested number of cycles. Saving at a different section replaces that one preset. No item or EU is stored in it.

1. Set the Bender and Wiremill selectors to 1. Put six single copper wires in the first inlet slot and nine steel ingots in the second. Leave room for both products in the HV Chest Buffer. Supply GT power.
2. With no controller selected, right-click the center of the inlet lid with the tool. Swap the inputs to send steel to the Bender and copper to the Wiremill. Set three bending cycles and two drawing cycles. Choose **Save preset**. The window closes with all materials still in the chest.
3. Open the same inlet and choose **Apply 3 + 2 cycles**. Check the two product rows and balances. Closing cancels. Choose the load button to approve one batch of three steel plates and eight fine copper wires.
4. When the machines finish, reopen and apply the same preset to the remaining six ingots and four wires. Confirm the next batch separately. Choose **Replace preset** only to change the saved pair.

The preview checks both assignments of the first two stacks. Reordering materials is fine. If the section, selectors, products or recipe costs differ, or the complete batch cannot fit, the preset is unavailable. A manual order remains possible when the section can offer another valid batch. Damaged or newer preset data is preserved and cannot be overwritten here. The direct machine and straight pair windows do not offer presets. Keep client and server builds matched.

### Ordering by finished quantity

M1l adds a **Need, pcs** field for each machine in the [HV square](#d00-experimental-hv-section). Enter the minimum number of **new** items for this batch. Finished goods already in storage do not count toward it. The number next to the field is the current maximum for that product.

1. With both selectors on 1, put six steel ingots and five single copper wires into the inlet. Right-click the center of the lid with the Configuration Tool. Check that the Bender gets steel and the Wiremill gets copper. Swap the inputs if needed.
2. Enter 3 for the plates and 10 for the fine wires. The Bender needs three cycles. The Wiremill makes four per cycle, so the preview shows three cycles, twelve fine wires and a surplus of two. Check the actual outputs, materials left and EU before approving.
3. Confirm once to load three ingots and three single wires. Collect all three plates and twelve fine wires below the buffer. Closing without approval leaves the inlet untouched.

The same calculation works with one shared input stack and in the single-machine window. If either request exceeds the physical limits, reduce the request or supply more room and material, then reopen. A batch is never shortened to fit. Editing cycles or choosing half or maximum clears that row's target. Changing the assignment or applying a preset clears both targets. A saved preset records the resulting whole cycles. No target is monitored in the background.

### Supplying a downstream output target

M1m lets you enter the number of **new finished items** you want from the next HV square. The tool works out which intermediate items to move. It counts matching raw material in the receiving chest. Goods already made and stored elsewhere do not reduce this production target.

1. Build the [two adjacent HV squares](#passing-a-batch-to-the-next-section) in one chunk. Use selector 1 on Wiremill 2. Put one single copper wire in inlet 2 and leave at least two more in buffer 1.
2. With no controller selected, right-click an uncovered face of buffer 1 with the [Configuration Tool](#content-001a). Select the single copper wire and choose **By output**. With both selectors on 1, copper wire initially shows the Bender and small springs. Press the machine button to select Wiremill 2 and check for fine copper wire. Switching clears the target.
3. Enter **10** fine copper wires. Three cycles produce **12**, including two extra, for 19,200 EU. Of the three single wires needed, one is already in the inlet. Approve the transfer of **two**. Closing before approval moves nothing.
4. Right-click Wiremill 2 with the same tool slot within 600 world ticks. The [M1v review](images/m1v-wire.png) shows slot 2 if six steel ingots are in slot 1 and the copper is in slot 2. Check **10 → 12**, three cycles and 19,200 EU. Choose **Edit** to change the source or amount. Approve loading three wires separately. Collect the twelve new wires below buffer 2. All six steel ingots stay in place.

This option requires one source buffer, one destination and an idle compatible machine with output space. Keep the material together in one of the first two occupied inlet slots. If the same input appears in additional stacks, consolidate them first. A covered target needs no transfer. A target beyond the displayed maximum cannot send a partial batch. Manual transfers remain available independently. No recurring job is created.

### Supplying two downstream output targets

M1n plans two products together before moving any material. Use the [two adjacent HV squares](#passing-a-batch-to-the-next-section) and the [LV Configuration Tool](#content-001a) in normal mode with no controller selected. Set Bender 2 to selector **2** for double plates and Wiremill 2 to **1** for fine wire. Both machines must be idle and able to discharge into separate slots in buffer 2.

1. Keep two steel plates and four single copper wires in buffer 1. Put one plate and one wire in inlet 2. Keep each material in one plain stack.
2. Right-click buffer 1. Select the plates, choose **Add second material**, select the wire and choose **By output**. Check both products and selectors. A machine button with an arrow switches the assignments and clears the targets.
3. Enter **1** double steel plate and **10** fine copper wires. Check the predicted inputs, EU, whole cycles, outputs and surplus. The Bender needs two plates and the Wiremill needs three wires. With one of each already held, approve a single transfer of **1 + 2**. Closing cancels both. If one need is already met, that row stays untouched.
4. Right-click the center of inlet 2 with the same tool slot within 600 world ticks. Verify one bending cycle and three drawing cycles, then approve the load separately. Collect one double steel plate and twelve fine copper wires under buffer 2.

With **four** plates and one wire in inlet 2, only two wires need to move. The [M1u review](images/m1u-pair.png) keeps both targets even without a saved preset. It proposes using **two of four** plates and all three wires for 40,704 EU. **Edit** opens the planner at the original targets of 1 and 10. No preset is created by either approval.

Use one source buffer and one adjacent inlet. The 64-item limit applies to the combined transfer. If both ingredients are already covered, proceed directly to the inlet. A changed recipe, lost access, stale stock or insufficient shared space blocks the transfer. The tool makes no reservation and places no automatic order. Use matching client and server builds.

### Planning with one ingredient only in the chest

M1w adds a manual route for the [same two squares](#passing-a-batch-to-the-next-section). No saved pair is needed. For example, leave **four single copper wires** in buffer 1 and **four steel plates and one single copper wire** in inlet 2. Leave the selectors at **2** for the Bender and **1** for the Wiremill.

1. Right-click buffer 1 with the unbound Configuration Tool. Choose [Plan both outputs with chest stock](images/m1w-source.png). If a saved pair opens first, choose **Manual transfer**.
2. Enter [1 double plate and 10 fine wires](images/m1w-goals.png). Check the maximum beside each field. The chest covers both plates. One of three wires is already there. Three cycles yield twelve fine wires, two more than requested.
3. Choose [Review transfer](images/m1w-transfer.png). **Edit** retains both targets. Approve **Transfer 2** to move two wires. The four plates stay in the chest. Closing either screen before approval moves nothing.
4. Within 600 world ticks use the same tool slot on the center of the inlet lid. Check [one bending cycle and three drawing cycles](images/m1w-load.png). Approve loading five inputs separately. Two plates remain in the chest and two wires in buffer 1. Collect the products below buffer 2.

The reverse route also works with all the wire in the chest. Keep the two ingredients in the first two occupied slots, each in one unmodified stack. A full stack can supply its own lane. If the button is missing, check the selectors, available inputs, idle machines and discharge slots. A duplicate ingredient stack can block the quote. The [manual quantity transfer](images/m1w-before.png) remains quicker for a known split.

### Supplying two products from one material

M1o lets both machines draw from one stack. Use the [two adjacent HV squares](#passing-a-batch-to-the-next-section), with an empty space below buffer 1 and a collector under buffer 2. Supply GT power, set both downstream selectors to **1** and enable automatic item output into buffer 2. Leave room there for two products.

1. Keep six single copper wires in a plain stack in buffer 1. Leave two more as the only stack in inlet 2. An empty inlet also works with enough wire at source.
2. With the [Configuration Tool](#content-001a) in normal mode and no controller selected, right-click buffer 1. Select the wire and choose **Two products from one material**. Enter **3** small copper springs and **10** fine copper wires.
3. Check the whole cycles and surplus. Two bending cycles need two wires and three drawing cycles need three. The total is five. Two are already in the chest. Approve the transfer of **three**. Closing before approval leaves the wire in place.
4. Right-click the center of the inlet lid. Check the [suggested load](#loading-a-transferred-batch) of **2** Bender cycles and **3** Wiremill cycles. For manual entry with five wires, choose half on the Bender first and maximum on the Wiremill second. Check both rows and approve loading separately. Collect four springs and twelve fine wires.

Keep client and server builds matched. The tool checks the shared supply and both output slots again at transfer. If the chest already covers both goals, proceed directly to loading. Another occupied inlet slot prevents sharing. The tool makes no reservation and starts no processing on transfer.

### Loading a transferred batch

M1p carries both targets from an approved [shared input transfer](#supplying-two-products-from-one-material) into one editable load preview. With the same Configuration Tool slot, right-click the center of the receiving chest lid as your next tool action within 600 ticks (30 seconds at 20 TPS).

- Look for **After transfer** and check the inlet slot and quantity. For three small springs and ten fine wires the preview starts at **2 + 3 cycles**. It shows four and twelve products with surpluses of one and two.
- Change an output goal to recalculate its cycle count. Changing a cycle count directly clears that lane's output goal. The existing personal preset is independent.
- Approve the load separately to put five wires into the two machines, or close the screen to leave them in the chest. Reopening starts with ordinary defaults. Closing never reverses the already approved transfer.

The suggestion belongs to one player session. A different tool destination, changed input stack, mismatched recipe, lost access or insufficient output space prevents reuse. If the suggestion is unavailable, check the current contents and plan manually. There is no stored order, reservation or automatic start. Use matching client and server builds.

### Supplying a shared batch from a preset

M1q lets buffer 1 find the material for [a personal preset](#reusing-a-pair-of-hv-recipes) at inlet 2. Use the [two adjacent HV squares](#passing-a-batch-to-the-next-section) with selectors **1**, powered machines, automatic output and space for two products. Keep client and server builds matched.

**Once per preset.** With five single copper wires as the only stack in inlet 2, right-click its lid with the [Configuration Tool](#content-001a) in normal mode without a selected controller. Choose **2** Bender and **3** Wiremill cycles. Save or replace your one personal preset. Saving leaves the wire in the chest and the machines idle. The preset records the whole batch, even if you originally requested fewer products.

**Repeat with two wires left in the inlet.**

1. Keep at least three single copper wires together in buffer 1. Right-click that buffer with the tool. Choose **Review preset · 2 + 3 cycles**. Even when the first stack is steel, the preview selects copper. Check four small copper springs, twelve fine copper wires and the destination.
2. Approve **three** wires. The five required wires include both already in the inlet. Closing before approval moves nothing. If the inlet already covers the batch, skip the transfer.
3. As your next tool action within 600 ticks, right-click the center of the inlet lid. Review the [editable load](#loading-a-transferred-batch) and approve it separately. Collect the products below buffer 2. Closing the load preview leaves the wire in the inlet.

The shortcut requires a single source buffer and a single receiving inlet. Only an empty inlet or one occupied by a single matching stack qualifies. If the saved recipes, section, stock or output room no longer match, check the setup or plan manually. **Back** returns to the original material selection.

### Supplying a preset with two different materials

M1r matches the two recipes in [your personal preset](#reusing-a-pair-of-hv-recipes) to separate stacks in one source buffer. It checks what the next inlet still needs for each machine. Use the [two adjacent HV squares](#passing-a-batch-to-the-next-section) in one chunk. Set Bender 2 to selector **2** and Wiremill 2 to **1**. Supply GT power, enable automatic output and leave room for both products in buffer 2. Keep both builds matched.

**One-time setup.** Place two steel plates and three single copper wires in inlet 2, one stack each. With the [Configuration Tool](#content-001a) in normal mode and no controller selected, right-click the center of the lid. Check **1** bending cycle for a double steel plate and **3** drawing cycles for twelve fine copper wires. Save the pair. Replacing an existing preset overwrites your one personal choice. Saving leaves the stacks and machine charges untouched.

**Repeat with one plate and one wire in inlet 2.**

1. Right-click buffer 1 with the tool. Choose **Review preset · 1 + 3 cycles**. The screen finds the two stacks in either order. Check the receiving chest coordinates, the predicted balances and the products.
2. Approve **1 + 2** to move one steel plate and two single wires together. A covered row shows zero and stays untouched. If both quantities are zero, go straight to the inlet. Closing before approval moves nothing.
3. Right-click inlet 2. Check the assignment and cycle counts. The [inlet review](#loading-a-supplied-pair) selects the saved cycles even with excess stock. If the shortcut has expired, use **Apply 1 + 3 cycles**. Approve loading separately. Collect the double plate and twelve fine wires under buffer 2.

When the chest already covers one ingredient, either [enter both targets manually](#planning-with-one-ingredient-only-in-the-chest) or use the saved pair below. Keep each input together in a plain stack. The combined transfer is capped at 64. A changed quote cancels both debits. If the preset is unavailable, check the selectors, available stock and output room. Manual transfers remain available.

### Topping up one material from a saved pair

M1s uses the same [two HV squares and saved pair](#supplying-a-preset-with-two-different-materials). Keep two steel plates and one single copper wire in inlet 2, and four single copper wires in buffer 1. There is no need to keep spare plates upstream.

1. Right-click buffer 1 with the LV Configuration Tool. The preset review opens when a complete ingredient is available only at the inlet. Check the chest coordinates and the two product counts. The Bender has 2/2 plates. The Wiremill has 1/3 wires. The only transfer is two wires, leaving two in the buffer.
2. Press **Transfer 2**. The covered stack stays where it is. **Manual transfer** returns to ordinary stack selection. Closing the preview moves nothing. If stocks or the preset changed, reopen the buffer to review them again.
3. Right-click inlet 2. Check the Bender and Wiremill cycle counts. The [inlet review](#loading-a-supplied-pair) keeps the saved **1 + 3** even with surplus stock. Approve the load separately. Collect one double steel plate and twelve fine copper wires under buffer 2.

The same rule applies with the machines reversed. Keep the covered material together in one plain stack among the first two occupied slots, including a full stack. A split supply, a missing ingredient, a wrong selector or blocked output can prevent the offer. If both materials are already sufficient, go directly to the inlet. Match client and server builds.

### Loading a supplied pair

M1t keeps the quantities from a confirmed preset transfer for the next tool use. Use the [same saved pair](#supplying-a-preset-with-two-different-materials) with **four** steel plates and one single copper wire at inlet 2. Buffer 1 contains four single copper wires.

1. Approve two wires at buffer 1. Both machines are still empty.
2. Keep the same tool slot. Within 600 world ticks, right-click the center of the receiving chest lid. The [review](images/m1t-review.png) shows two of four plates and all three wires. Check the expected double plate, twelve fine wires and 40,704 EU. **Edit** opens the full planner with the proposed counts. Closing leaves everything in the chest.
3. Approve loading five items. Two plates remain in the chest and two wires in buffer 1. Collect both products below buffer 2 after processing.

The shortcut lasts for one use in the same session. If the section, stock or preset no longer matches, check the current plan and reapply the saved counts as needed. A failed load does not undo the earlier transfer. [Two manual targets](#supplying-two-downstream-output-targets) and [one machine target](#supplying-a-downstream-output-target) now have their own one-use reviews. For one target click the requested machine, for two click the inlet. Other tool uses, closing the review or leaving the session discard the suggestion. If it expires, verify the material and counts in the ordinary planner before loading. Use matching client and server builds.

## NET-002a

[GT5-Unofficial 5.09.54.265](https://github.com/GTNewHorizons/GT5-Unofficial/tree/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech) registers an MTE through the ID constructor of `CommonMetaTileEntity` between GT preload and postload. Following `MTETieredMachineBlock` and `MTEMonsterRepellent`, GTIE registers one prototype during FML initialization after GregTech. Each placement gets a fresh instance. The GT base tile owns the owner UUID. The GT machine item uses metadata 29300, name `gtie.industrial_controller.mk1` and tier `VoltageIndex.MV`. The casing uses GT’s paintable MV surface. GTIE supplies its own front panel.

29300 is a GTIE save-format choice. It is outside GT reserved ranges and the pinned `MetaTileEntityIDs` enum. GT rejects an occupied slot. Never dynamically renumber a world on conflict. Recheck the full pack and add-ons before distribution. No claim of a global ID allocation.

## NET-002b

The MK I accepts one MV packet per tick (up to 128 V, any face) and has no EU output. GT5's `BaseMetaTileEntity.injectEnergyUnits` may accept a packet larger than the remaining space. The MK I advertises zero available amps above 8064 EU to leave room for a whole MV packet. This also defers smaller packets near capacity. The base tile remains the only store and serializes `mStoredEnergy`. GTIE adds no alternate charging path.

Each enabled server tick costs 16 EU even before sensors are attached. The controller uses `IndustrialNetwork.consumePowerTick`, checks GT's non-forced debit and verifies the actual remainder. A shortfall leaves the balance untouched. The final 16 EU pay for one active tick. Disable, missing or mismatched owner, invalid energy, or unload stops the network. Power is never inferred from the saved GT active bit.

The [physical power test](qa.md#physical-mv-power) accounts for three losses upstream of the controller in GT5 5.09.54.265. `MTEBasicBatteryBuffer` discharges below one third of its capacity. At MV, `GTModHandler.dischargeElectricItem` requests 134 EU from the cell to store 132 EU (`V[2] + B[2]`). `BaseMetaTileEntity.handleEUOutput` charges 130 EU for a successful 128 V packet above the buffer's 2048 EU reserve. `LoaderMetaPipeEntities` sets the loss of 1x insulated copper to 2 EU per metre. `PowerNodePath` and `PowerNodes` apply that loss, leaving 126 EU at the MK I one block of cable away. These values describe the test circuit only. GTIE does not deduct them again.

The root controller UUID is the network ID for this single-controller MVP. `gtieController` stores version 1 and the two UUID halves. A placement without this tag gets an ID on the first eligible server tick. An unrecognized or malformed tag is preserved and blocks operation. See DATA-001a for the save-wide checks.

### First startup after a failed save

If GTIE [cannot save your changes](#network-save-warnings), you can leave a new MK I wired to MV. Sneak-right-click the center of its face with the Configuration Tool to check why it is waiting. After a successful world save an enabled controller at a free position retries automatically. A disabled controller still needs enabling. A position reserved by another controller still requires the usual recovery procedure.

GT5 can deliver energy before the first controller tick. During a failed write the server advertises zero input amps for a new MK I belonging to the affected owner. It also defers assigning a UUID and registering the network. An ID found only on a tile cannot start a new network during the failure. Existing networks keep working. An unloaded controller may rejoin only on an exact declaration match including owner, UUID, position and faces. An unreadable registry prevents registration for everyone.

A normal unsaved edit does not pause startup. The failed-write state lasts only for the current server session. The recovery message confirms the previous changes. New declarations still need a subsequent save. See the [power and restart check](qa.md#first-mv-packet-after-a-failed-save).

### Measuring MK I power

On a [connected terminal](#gui-001k-and-net-003f--connecting-a-terminal), right-click with an empty hand and choose **Power**. The [power view](images/ux02-power.png) separates the current reserve from the last 20 measured ticks. At 6 EU the controller needs another 10 EU to pay for one tick. Check the MV supply and energy cable. If the controller is switched off, enable it first. A full window of 20 paid ticks can still leave too little charge for the next tick.

The view shows received EU, spent EU and their difference for this MK I alone. A missing sample leaves the window totals blank. Interrupted telemetry hides the balances until a fresh update arrives. **Back to sensors** returns to the same search. This view only reads the existing terminal feed.

Hover over the MK I charge in the terminal or sneak-right-click your MK I with the Configuration Tool. After 20 consecutive intervals the owner sees the EU received and spent during the last 20 controller ticks. A running MK I that received 0 EU and spent 320 EU is using its reserve. Check the supply before the network stops. A nearly full buffer can also pause intake until a full packet fits.

The meter counts energy reaching the controller after cable losses. [GT5](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/metatileentity/BaseMetaTileEntity.java#L1855-L1881) enforces the shared input limit of one amp per tick. For example, three 128 V packets through one metre of insulated copper deliver 378 EU. The outgoing total counts only verified 16 EU debits. The input total equals the change in stored EU plus those debits. A packet arriving after the controller tick can appear in the live balance before the next interval includes it.

The server stores twenty balances and a payment mask in memory per MK I. It discards history on disable, unload, reload, an interrupted tick sequence or an invalid change. The first balance establishes the baseline. Measuring changes neither energy nor quest progress. Page flag `0x08` requires the power record and appends the received EU as a two-byte integer (0–2,560) and one byte for paid ticks (0–20). Deploy matching builds on both sides.

## NET-003a

The block keeps its existing registration and translation keys. Forge 1.7.10 build 10.13.4.1614 calls `Block.createTileEntity` for a block with `hasTileEntity(metadata)`. The tile ID is `gtie:data_cable`. Only a server-side player placement via `onBlockPlacedBy` sets the owner and a fresh node UUID. The v1 `gtieCable` compound stores the two UUIDs and a six-bit port mask in DOWN, UP, NORTH, SOUTH, WEST, EAST order. New placements allow all six faces. A malformed or future payload stays inert and is preserved. Old passive blocks without owner data remain unclaimed. Use new placements in a disposable world until migration is tested.

`MTEIndustrialController.bindCable` is an internal server operation. The live cable and actor must share the controller owner. Each new binding requires a free position and UUID in the save, the same dimension, space within the cable cap and an adjacent reachable controller or cable with matching opposite ports. Placement alone creates no connection. Breaking the middle cable splits the graph. A replacement needs an explicit binding. Connectivity describes physical reachability and is independent of EU availability.

The pinned `World.blockExists` checks `ChunkProviderServer.chunkExists` before block or tile access. Placement marks the current chunk via `markTileEntityChunkModified`, avoiding the neighbor reads of `TileEntity.markDirty`. No cable update loop or world scan runs. Invalidation, tile reload and chunk unload detach the live link. The registry keeps declarations across unload.

## NET-003b

Right-click an owned MK I to select it, then right-click cables outwards from the controller. To unbind a cable directly, sneak-right-click the center of its face immediately after selecting the MK I. Sneak-right-click a supported GT machine for owner-only diagnostics. Selection belongs to the player on the logical server. The tool writes no credentials or target coordinates into item NBT. Reselect the controller after replacement or loss of the selection.

In Forge 10.13.4.1614, `ItemInWorldManager.activateBlockOrUseItem` posts `PlayerInteractEvent` and calls `onItemUseFirst` before checking `useItem` and `useBlock`. The tool observes the event and checks its final result, actor, world, position and side inside the item callback. The client returns false to allow `PlayerControllerMP` to send the normal interaction packet. `NetHandlerPlayServer` can replace the held stack with a copy. The server checks the equipped tool, range to the clicked block (up to eight blocks), loaded dimension, current controller instance, owner and both edit permissions. A selected controller can stay behind as the owner extends the line. Each clicked cable must still be within reach. The tool overrides the 1.7.10 default of `Item.canItemEditBlocks()` to avoid bypassing a player's disabled `allowEdit`. Actions share a four-tick cooldown. Test third-party claim integrations separately.

An MK I grants at most 32 conductor expansions per world tick. Queries and edits share that allowance. A rebuild resumes from its frontier, and another topology change invalidates the frontier, reachability and readings. Until a traversal finishes, loaded sensors return WAITING without an old reading, polling is suppressed and new bindings wait for a retry. Controller and cable unload revoke live connectivity. A chunk reload preserves node identity. See DATA-001b for verification. The budget is per controller. Global telemetry scheduling belongs to NET-004b.

The [crafted kit check](qa.md#deploying-a-crafted-kit) exercises the same Forge entry point for placement and tool clicks. GT5-Unofficial 5.09.54.265 `ItemMachines.placeBlockAt` reads the MTE ID from the stack and assigns the placing player's UUID. The monitoring item uses the south edge of the top face to reach the side behind the cable via `GTUtility.determineWrenchingSide`. The owner and visitor pass the same tool between them. The terminal and sensor must both deny the visitor.

### Connecting a hidden Data Cable

Select your MK I with the Configuration Tool. Right-click an unbound terminal or aim at the edge of a machine nearest its installed Monitoring Cover. If a single loose Data Cable can connect that device to the selected network, check the coordinates in chat. Sneak-right-click the same terminal or cover within ten seconds (200 server ticks) to bind both together. You can still bind the cable directly and then bind the device. Wiring can be done before applying EU. The first reading needs a powered controller.

The preview reserves no slots. The server checks the loaded blocks, identities, owners, edit rights, reciprocal ports, free slots and selected feed before committing either link. The cable must be within eight blocks and editable on every side. A new direct path, an ambiguous cable, an expired confirmation or a changed target cancels the operation. After confirming, release sneak and right-click again before deliberately removing that link. Holding sneak and use cannot immediately undo the pair. No confirmation survives logout. The registry saves the ordinary two members.

If **two cables** are enclosed, use the same gesture on the new terminal or cover. The tool lists the cable nearest the network first. Confirm only when the message offers to connect both. This requires one eligible route from the device to a single live feed. Both cables must pass the checks above, with room for two cables and the device after offline reservations. Confirmation checks the same tiles, ports and feed again. If access changes or a shorter path opens, nothing from the offer is added. Inspect the device again to see the new route. The three members use the existing save format.

### Repairing from a connected cable

When the disconnected junction is buried, select its MK I with the Configuration Tool. Right-click the edge of the last connected Data Cable pointing toward the break. Check the one or two cable positions in order from the connected end. Sneak-right-click the same edge within 200 ticks to restore the branch. Leave both end blocks in place. A center click inspects the line. After selecting the MK I again, a sneak-click on the center still unlinks that cable.

The [GT wrench grid](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/util/GTUtility.java#L2618) determines the port. Both ends must be bound to the selected MK I. The tool requires a single feed and one confirmed disconnected neighbor at the far end. A direct repair takes priority. Keep each loose cable and the far node within eight blocks and editable on every side. The server rechecks the route, loaded objects, identities, permissions and slots at confirmation. A changed route, a different edge or a pending cable cancels the repair. A held confirmation cannot disconnect the feed. When a branch has multiple possible destinations, bind the loose cables individually. Only a new powered poll can restore readings.

### Connecting covers from a cable

Select the MK I, then right-click an edge of a connected Data Cable toward an installed, unbound Monitoring Cover. The tool lists the number and directions of eligible machines **from the cable**. For example, NORTH and SOUTH mean the machine north of the cable with a south-facing cover and the one south of it with a north-facing cover. Sneak-right-click the same edge within 200 ticks to bind the listed covers together. A corner targets the opposite side using GT's wrench grid. To bind just one, use the machine edge directly.

Right-click the center to inspect the cable. To disconnect the cable deliberately, reselect the MK I and sneak-right-click the center. A stray sneak-use on an edge cannot unlink the branch.

The server checks the six adjacent ports on demand. Each listed cover must face the loaded cable, have an unreserved UUID and belong to an owned, editable GT machine within eight blocks. The cable port must also be editable. Confirmation requires the same live cable and cover instances, the same eligible set, a complete route and enough free slots for the entire group after counting offline reservations. An expired or changed offer binds nothing. No items or EU change hands. Each face uses a normal sensor slot and waits for a paid poll. Only distinct reporting machines count toward [eight machines](questbook.md#eight-machines).

### Restoring a cable through a bound device

Select the MK I. Right-click the disconnected terminal or the machine edge nearest its disconnected Monitoring Cover. For a break before a junction, right-click the first disconnected cable after the break. Restoring its input can reconnect the whole branch. If one loose Data Cable can restore the link, the tool offers its position alongside the usual break report. Sneak-right-click the same node within 200 ticks to bind only that cable. To unlink the node instead, reselect the controller first, then sneak-right-click the cable center, terminal or cover edge directly.

If **two enclosed cables** have lost their bindings, inspect the disconnected device as above. The tool offers both positions, starting at the connected end. Check the order and sneak-right-click the same target within 200 ticks. Aim at the same edge for a cover. The MK I needs two free cable slots and a single eligible feed. It binds both cables together and keeps the existing device in its original slot. The preview reserves nothing. If either cable changes, access is revoked or a shorter route opens, inspect again before trying to repair.

If a save still lists a previous cable at the replacement's position, the tool reports the coordinates of the new cable. Confirm from the same bound terminal, cover face or disconnected cable within 200 ticks. The MK I replaces the old cable identity in its existing slot, even at 256 cables. The surrounding blocks and their links stay in place. A normal loose cable without a previous reservation still needs a free slot.

These repairs require the [same reach and permissions](#connecting-a-hidden-data-cable) at inspection and confirmation. The server checks the exact loaded device, cable, reciprocal ports and live feed. Only the old cable at the verified replacement's position may be waiting to rejoin. Another pending cable, a changed reservation, ambiguous candidates or an independently restored path cancels the offer. The next powered poll supplies fresh readings. For [cable diagnosis](questbook.md#cable-diagnosis), keep a working path to a terminal and observe the affected row before confirming.

## NET-003c

With the Configuration Tool, right-click an already bound cable or terminal to inspect the data path to the selected MK I. The server checks the actor, live tile, owner, network, loaded declaration and exact node before reporting reachability. While topology is being rebuilt, the existing retry message takes priority. The probe leaves binding and power unchanged. A connected path does not imply that the MK I has enough EU. Sneak-right-click the cable center or the terminal to unbind unless [confirming a repair](#restoring-a-cable-through-a-bound-device).

## NET-003d

When the owner selects a loaded MK I, the Configuration Tool reports free cable, sensor and terminal slots in that order. The server counts declarations once on selection, including disconnected and unloaded members. Unbinding frees the slot. It checks the live controller and owner before returning any counts. This query does not load chunks, poll sensors or change the registry.

## NET-004a

The LV Monitoring Cover uses the existing quest target `gtie:monitoring_cover`. The inventory item and installed cover use separate GTIE sprites. Sneak-right-click a free face of an owned GT machine. The server checks the actual Forge click and edit rights through the same superclass as the Configuration Tool. The client sends the normal interaction packet and leaves placement to the server.

If the Data Cable hides the free face, sneak-right-click the edge nearest the cable on a visible side. A corner targets the opposite face. This works even if the visible side already has a cover. Use the Configuration Tool separately on the same edge or corner to bind the new sensor.

For NET-004ai the server checks edit rights on both the clicked and target faces. GT5-Unofficial 5.09.54.265 uses the wrench grid on bare faces, but `BaseMetaTileEntity.onRightclick` keeps the clicked side when it carries a cover. In that case only, GTIE sends the edge or corner action to the free target's center through `BlockMachines.onBlockActivated` on the same machine. The original Forge event must allow both block and item use. GT still checks access and placement rules, attaches one cover, handles stack consumption and returns the item on removal. The passive cover allows the same energy, item, fluid and redstone traffic as an uncovered face. No redstone output, extra tick loop, GUI or client telemetry is added.

GT owns the face, current machine owner and cover serialization. Server placement assigns a random node UUID. Cover data v1 stores only version and UUID halves. Unsupported or malformed data stays inert and round-trips without generating a new identity. GT cover copy/paste is disabled. A replacement gets a new UUID. The owner-scoped `GtTelemetryAdapter` checks the dimension, loaded block, live tile and MTE, current owner, face and UUID before returning an immutable active/idle and EU reading. Bare machines still support the hand diagnostic only. The registry also verifies identity for network membership.

## NET-004b

Use a loaded MK I and an owned GT machine. Select the MK I with the Configuration Tool, bind cables outwards, and put a Monitoring Cover on the face against the last cable. Aim at the edge of a visible machine face toward that cable and right-click with the tool. To unbind directly, sneak-right-click that edge immediately after selecting the MK I. GT5-Unofficial 5.09.54.265 `GTUtility.determineWrenchingSide` maps corners to the opposite face. Sneak-right-click the center for the existing hand diagnostic. A controller remains a root. Sensors on different faces of one machine are independent endpoints and never forward a signal.

The logical server uses one queue across dimensions. Forge 1.7.10 posts `TickEvent.ServerTickEvent` on the FML bus before and after the world ticks. During the tick, powered MK Is submit at most one request per network. At END, unserved networks keep their place and must renew their request on the next tick. A served network rejoins at the back. Each network examines at most two slots per tick and the server spends at most 64 slots, including disconnected or failing sensors and expired entries. Controller stop cancels outstanding work. Server stop clears the queue.

A sample expires after 100 server ticks. STALE retains the original sample time and hides its value. ERROR denotes an adapter exception. UNAVAILABLE denotes an unsupported reading. Power loss, path edits and controller invalidation clear cached readings. GT cover removal, destruction or unload detaches the live binding. Sampling and snapshot access recheck the actual host, owner, face and installed UUID so a missed callback cannot expose a replacement. The Configuration Tool still reads a local diagnostic.

### When a machine is waiting to check inputs

An MV macerator holding quartz at 960 EU needs another 64 EU before GT can check the input. Hover over **Low EU** in the powered terminal or use the Configuration Tool on the bound cover or directly on the machine. Charge the machine to at least 1,024 EU and allow GT to recheck. The LV threshold is 256 EU. Clearing this warning does not guarantee a matching recipe or enough energy to finish it.

This applies to enabled, idle, standard electric `MTEBasicMachineWithRecipe` machines with an item in a regular input slot. Selector, battery and output slots alone do not qualify. GTIE reads the [GT5 recipe check threshold](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/metatileentity/implementations/MTEBasicMachine.java#L675-L724) without invoking the energy check that changes GT's scanner flag. Sampling never tries a recipe.

The server tags an `IDLE` row with `0x20` and sends two 32-bit integers (stored EU and threshold) followed by the 64-bit capacity. The decoder requires `0 ≤ stored < threshold ≤ capacity` and rejects other tags on the same row. Update both sides together. Older clients reject these pages. The page size and world format are unchanged.

### When a recipe runs out of EU

On a powered network the terminal and bound cover report an EU pause with the machine's live buffer. Sneak-right-click the center of a machine face with the tool for a direct reading. Check the machine's supply and allow GT to retry. An ordinary idle machine may need input or output space instead. If the MK I loses power, the terminal hides the reading.

GT5-Unofficial 5.09.54.265 resets progress to −100 on a failed debit in `MTEBasicMachine.onPostTick`. An enabled electric non-steam machine with a positive recipe cost and duration can be counting down or still stuttering at zero. The pause takes precedence over the lagging active flag. Positive progress ends the pause even during the five ticks before GT clears its flag. A pause supplies no recipe completion evidence to BetterQuesting. GT alone owns the input, retry, EU costs and output.

The idle filter includes paused machines. The server tags their `IDLE` rows with `0x40` and keeps the two EU values in the existing 16 bytes. The decoder requires positive capacity and a valid balance. Older clients reject pages with this tag, so deploy matching builds. The detail expires with its sample and adds no world data.

## NET-002c / GUI-001e / NET-004c

Sneak-right-click an owned, verified MK I with the Configuration Tool, or hover over its charge in the terminal header. Both views read the server buffer without drawing power. Disabled takes precedence over the previous tick. A paid tick can leave 0 EU and still be running. Otherwise a balance below 16 EU means insufficient power and 16 EU or more means ready for the next tick. After restart the tool can read a disabled MK I only if the offline registry entry matches its owner, UUID and exact location. This leaves the network offline and input locked. An unverified identity or an invalid raw balance exposes no MK I reading.

The terminal includes the controller even with zero sensors or no matches. Bit 6 of the page index marks a trailer after the rows with the status byte (1 disabled, 2 low, 3 ready, 4 running) and signed big-endian short (0–8192 EU). The decoder rejects malformed lengths and inconsistent states. Unmarked legacy pages clear the controller field. Use matching client and server builds since older clients reject the new pages. The existing filter and timeout rules hide both the label and its tooltip.

To inspect a linked Monitoring Cover, select its MK I and right-click the machine edge nearest the cover again. The tool verifies the loaded host, owner, face, UUID and live network, then reports the last sensor state or the broken cable path. Inspection never polls the host, marks a quest repair or moves the binding. After a repair offer, sneak-right-click on that edge [confirms the repair](#restoring-a-cable-through-a-bound-device).

## NET-002d and NET-002e

The terminal tooltip and the owner's tool reply derive the reserve from the same validated MK I balance. Divide by 16 EU and discard the remainder. An already paid tick can be running with zero ticks left. A disabled controller can have reserve without spending it. Both views drop the figures when the reading is unavailable.

The controller advertises one input amp only when the full MV packet fits and its identity allows input. Above 8064 EU, show how much space is missing for 128 EU. At or below 8064 EU, omit that warning. The shared GT amperage limit still applies for the current tick. The tool separately reports an identity lock on a verified offline controller and tells the owner to enable it to reconnect. A live terminal requires an attached root. These checks add no packet fields, saved state or EU operations.

## NET-004d / NET-003e

Select the MK I with the Configuration Tool and right-click the machine edge by a linked Monitoring Cover. The server verifies the controller, owner, loaded host, cover face, ID and binding. The reply carries only the status, age or repair location. The tool reads the telemetry scheduler clock and the existing snapshot. The last valid sample expires at age 101. A missing or future timestamp gives no age. Reading the status never renews the sample.

When a live cable is unbound or removed on a powered network, the transient break record retains the removed node. After traversal, a disconnected sensor can identify that cable even several blocks upstream. A bypass, a refilled position, a conductor unload or a loss of power suppresses the coordinates. Removing another cable before traversal finishes makes the location ambiguous. The tool then gives the general path warning. Only an observation on the terminal can arm quest recovery. The tool never sends a terminal packet or changes saved data.

## NET-004e

On a linked sensor reporting NO_POWER the tool asks the same selected MK I for its owner-checked power status. A disabled controller takes precedence over the buffer amount. For LOW_POWER, report only the deficit for one tick using the verified buffer and the existing tick cost. Other cases keep the sensor state without guessing a cause.

## NET-004f

For an unlinked Monitoring Cover the tool uses the result of the actual bind attempt. The controller checks the owner, host and installed face. An exact offline declaration can rejoin at capacity. A [stale link on the selected MK I](#repairing-an-offline-link) requires confirmation. Other conflicts, including a reservation on another MK I, get a generic refusal. A new sensor needs one of 32 slots, including slots reserved offline. Once a slot is available the server either waits for traversal or tests the connection on that face. Only a missing path yields the adjacent block coordinates. The cover stores a live link on success. An ordinary retry needs no new item, extra poll or EU payment.

## NET-004g

Select the MK I and right-click the machine edge by a bound cover. The status applies to the first listed face. The other names identify installed covers bound to the same controller, even if a cable has been disconnected. The server checks at most five additional faces on the loaded host. Each needs edit permission and a live link with the matching owner, UUID, position and face. The tool reuses read-only inspection and sends translatable chat components in one private reply. It does not poll the host or mark a repair. An unfinished traversal still yields the wait message.

## NET-004h

Sneak-right-click the center of a face on an owned GT machine with the Configuration Tool. The normal local diagnostic also lists unbound Monitoring Covers on that machine. Aim at the center because sneaking on an edge can unbind a cover. No controller selection is needed to inspect a machine. The MK I retains its own power diagnostic.

The tool checks at most six sides of the verified host. Each listed side must be editable and have a valid installed sensor with both UUID and face free in the save registry. Offline reservations remain hidden. A full controller can still leave a cover unbound. The list makes no promise of capacity or connectivity. To bind, select an MK I, release Sneak and use the tool on the edge by that cover.

## NET-004z, NET-004aa and NET-004ab

The center diagnostic on a machine with no Monitoring Cover checks the selected MK I again. For a running controller with a completed traversal and a free sensor slot, inspect at most six neighboring tiles in loaded chunks. A candidate needs a free face in the save registry, edit access, a matching cable port and both GT placement checks (`CoverPlacer.isCoverPlaceable` and `IMetaTileEntity.allowCoverOnSide`). The preview creates no sensor UUID or reservation.

Prefer a reachable cable bound to that MK I. If only a loose cable qualifies, check its owner, free identity and position, available cable slot and accessible feed from the selected MK I. Show the cable address before the face. The player performs each action separately. Existing Monitoring Covers retain their normal diagnostic.

With no selection, prefer cables already bound to a running MK I. Verify each cable against its saved declaration and loaded tile. Check edit access to the controller and reserve no slots. Multiple contacts with one eligible controller give one suggestion. Two eligible controllers suppress the suggestion. The lookup leaves the selection empty.

For NET-004ag, if no bound cable qualifies, consider a single editable, unreserved loose cable facing the machine. Require a live input, room for the cable and a free sensor face that GregTech permits the owner to cover. Check these conditions before resolving competing controllers. Show the unique MK I address, cable action and installation side in that order.

For NET-004ah, if the inspection lists exactly one accessible unbound Monitoring Cover and the player has no selection, check its actual port. Use the [initial route checks](#net-003al-and-net-003am) for a connected cable or up to two loose cables. Limit suggestions to a unique running MK I. Keep the local face list even when no route qualifies. Both inspections leave controller selection and binding to the player.

## NET-004ac and NET-003ag

When no existing cable qualifies for the first cover, check the six neighboring positions for one missing Data Cable. A new terminal uses the same check after the selected MK I returns `NO_PATH`, subject to existing controller and loose cable guidance. Require an unreserved terminal or a free, installable sensor face. Selection, owner, power, topology and capacity checks apply to both steps.

Only consider loaded air below the top layer. Check edit permissions, Minecraft placement and collision rules, whole-block availability across the save and a reachable controller or cable port on the same network. Verify the feed against its live tile. A second usable site suppresses the hint. Multiple feeds into one site are fine. This click creates no cable, identity or reservation. Placement and each bind still run their normal server checks.

## NET-004ae

On a bare machine, prefer an attached live cable, then an immediately bindable one, then a single adjacent placement. Competing placement sites suppress further advice. If none of these routes applies and exactly one eligible loose cable touches an installable face, check its open ports for [the first cable in binding order](#net-003aj-net-004ad-and-net-003ak). This requires two free cable slots. The tool tells the owner to place the first cable only if it is missing. Each inspection recalculates the remaining steps through installation of the first cover.

## NET-004i

With the MK I selected, inspect a linked cover at the machine edge. The owner sees the state and exact stored EU and capacity from the same immutable network sample as the terminal. The first face in the reply identifies that sensor. A genuine zero is visible. Only ACTIVE and IDLE carry readings. A sample aged 100 server ticks remains valid, while age 101 hides the values. Inspection cannot renew the sample, poll a machine or count toward BQ telemetry. The separate center diagnostic still reads the local machine directly.

## DATA-001a

Forge 10.13.4.1614 shares `World.mapStorage` across dimensions for the save handler. `WorldServerMulti` reuses the primary world's storage. Use `World.loadItemData` and `setItemData` on the logical server. The save key is `gtie_networks`. Keep the Minecraft `data` wrapper in `data/gtie_networks.dat`.

Schema 1 stores an integer `version` and a `networks` compound list. Each record stores long `ownerMost` and `ownerLeast` and an ordered `nodes` compound list starting with the MK I. Each node has long `idMost` and `idLeast`, a stable `kind` string and integer `dimension`, `x`, `y`, `z` and `faces`. The root UUID identifies the network. A block reserves its whole position. A sensor reserves a single face. The registry rejects a reused UUID anywhere in this save, including another dimension. It uses the same limits and occupancy checks for edits and decoding. Membership edits mark the save dirty. EU stays in GT. Live flags, queues, topology, tool selection and readings never enter this payload.

`MapStorage.loadData` constructs the object before opening the compressed file and may cache it even on a read error. Start locked. Initialize a new registry only on confirmed absence. Validate the complete file into a separate registry before exposing it. Invalid or future data disables registration and writes for the save. Do not delete the file to bypass this check. Stop the server and investigate a backup. Vanilla storage saves this file separately from chunks, so crash consistency across the two is still unverified.

A saved MK I only activates at its declared position for its owner. A cold or conflicting saved identity accepts no EU until verified. A root unload clears live state for every member. A cable or cover unload clears that endpoint and invalidates reachability. Existing declarations must match the owner, UUID, kind, position and ports, and pass the live path checks. Unbinding or normal removal releases the matching reservation. Removing the root releases the network. Worlds without this registry have no prior declarations to restore. Keep legacy unowned cables inert. See DATA-001b for restart and migration behavior.

## DATA-001b

The [deployed kit restart](qa.md#restarting-a-deployed-kit) checks rejoin while the MK I has no power. An adjacent GT5 MV 1x1 battery buffer retains 2122 EU. Its 2048 EU minimum leaves only 74 EU available. In GT5 5.09.54.265, `BaseMetaTileEntity.handleEUOutput` needs 130 EU for a 128 V packet. A single 134 EU lithium discharge adds 132 EU to the buffer, allowing one packet and leaving 2124 EU. Depending on tile order, the first 16 EU debit occurs on the delivery tick or the next one. The same open terminal must show two current readings four ticks apart and hide stored EU and capacity again when power runs out.

On restart, decode declarations offline. GT5-Unofficial 5.09.54.265 calls `IMetaTileEntity.onPostTick` from `BaseMetaTileEntity.doPostTick`. An enabled MK I submits pending members for end-of-tick verification. Forge 10.13.4.1614 queues chunk tile removals in `Chunk.onChunkUnload` and calls `TileEntity.onChunkUnload` during world processing. The GT unload path suspends the graph, while `BaseMetaTileEntity.invalidate` calls `onRemoval` before discarding the MTE. This lets even an inactive matching root release its declarations. A stale request must be renewed in the current server tick. Stop and removal cancel both queues.

Recovery checks up to eight declarations per network and 64 globally each tick across dimensions, independently of the two and 64 sensor polling budgets. These are provisional engineering limits. A failed lookup moves to the back with a ten-tick retry delay. Only offline declared cables, terminals and covers enter this queue. No chunk tickets, force loads or discovery scans. A lookup revalidates the controller tile at its registered position and the exact loaded endpoint, including ownership, UUID, face or port mask. Success changes only the live state. It never adds a member or rewrites the registry. A machine can return before the intervening cables. It stays disconnected until a complete reciprocal path exists. A reading requires power and a new sample.

No NBT version change. For a backed-up v1 test world from before the registry, an enabled MK I retains its UUID and registers only itself. Explicitly bind owned cables from the controller outwards and then bind the installed covers. Legacy unowned cable blocks remain inert. A missing registry cannot reconstruct intent. A malformed or unsupported registry stays locked. If chunks and registry diverge, conflicting identities remain reserved and offline until explicitly resolved.

### Placing equipment in Survival

If the server cannot read the network registry, it [prevents removal](#removal-during-save-failures) and keeps protected equipment in your hand when you try to place it. This covers the MK I, Data Cable, Industrial Terminal and any GT machine carrying a Monitoring Cover. Check the world backup before continuing. Ordinary machines without that cover still place normally. A fresh world with no registry file allows placement. A readable registry with a failed write allows [wiring a new MK I while waiting for recovery](#first-startup-after-a-failed-save).

The server sets only `PlayerInteractEvent.useItem` to `DENY` before Forge 1.7.10 calls `ItemStack.tryPlaceItemIntoWorld`. Activation of the clicked block retains its existing permissions. For GT's shared machine item the server checks the MK I damage value and the installed covers in `gt.covers`. It compares the saved stack IDs with the registered Monitoring Cover ID without loading cover data. An oversized list of more than six faces also blocks placement during a read failure. The ordinary server response corrects the block and stack on the client. GTIE never places a temporary server tile or creates a refund item.

### Removing equipment in Survival

Use a level 1 or better pickaxe for a Data Cable or Industrial Terminal and a level 1 or better wrench for the MK I. If the tool cannot harvest the block, the server leaves it and its connections in place. Removing the MK I dismantles its network.

The first valid break attempt stops if your MK I has stored EU or saved connections, or your GT basic machine with a Monitoring Cover has charge or an unfinished recipe. Read the warning before proceeding. To save the batch, restore power, let it finish and collect the output. Disconnect the supply and use up the charge where possible. A confirmed break can still lose EU or discard unfinished work.

To confirm, repeat the break on the same machine within 200 ticks, **changing stance**. Start crouched and finish standing to keep the covers on the machine. Start standing and finish crouched to use GT's usual separate cover drops without Silk Touch. Holding the mining key in one stance never confirms a warning. A new machine, changed warning or reconnect requires a fresh attempt. An empty, unconnected MK I or a drained basic machine with no pending work follows normal harvesting.

[GT5's basic machine](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/metatileentity/implementations/MTEBasicMachine.java) keeps a positive maximum progress during an EU stall, even with negative progress and the active flag off. GTIE checks that value on the server. Only the current player's warning and a weak reference to that machine instance are needed. No charge, pending output or confirmation is copied into an item or save.

Forge 10.13.4.1614 calls `ForgeHooks.onBlockBreakEvent` before tool wear. In `ItemInWorldManager.tryHarvestBlock`, even a failed harvest can reach `removedByPlayer` and invalidate the tile. GTIE cancels the break when the block's own `canHarvestBlock` fails. For GT's shared machine block, the guard covers the MK I and the owner's machines with a valid Monitoring Cover. On those machines, losing the block before GT generates its drop also skips sensor cleanup. With the right tool GT packs the cover into the machine and releases its sensor slot. [GT tiered machines](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/metatileentity/implementations/MTETieredMachineBlock.java) use wrench level 1 at MV. Successful breaks still use the normal Forge and GT drop paths. The guard applies to Survival players and leaves automation, creative removal and world edits alone.

### Repairing an offline link

If the block is gone but the MK I still counts its slot, back up the stopped world first. After restart, select that MK I with the Configuration Tool. Right-click the face of an ordinary solid block pointing into the empty space. Place a temporary stone block beside the gap if necessary. For a missing machine, put the stone on the side where the Monitoring Cover was installed. For example, click the top of a stone underneath the gap to select the former bottom cover. Check the reported device, coordinates and cover face. Sneak-right-click that same stone face within 200 ticks to release just that reservation. Retry the new connection.

If a solid wall now occupies the missing **Data Cable or Industrial Terminal** position, right-click the wall itself after selecting the MK I. Check the device and coordinates before you sneak-right-click the same face within 200 ticks. An empty gap directly in front of the wall takes priority if it has an eligible reservation. Choose another face to avoid that gap. The tool leaves the wall in place and frees only the indicated offline slot. It accepts loaded normal cubes without a tile entity. A changed block, metadata, face, permission or reservation cancels confirmation.

If the wall replaced a **machine with Monitoring Covers**, select the MK I and point at the old cover face. Use the [GT wrench grid](#repairing-from-a-connected-cable) to reach a hidden side. For example, the north edge of the top face selects NORTH. Check the reported coordinates and direction. Sneak-right-click the same spot within 200 ticks. Moving to a different edge that selects another cover cancels the operation. The other reservations remain in place. You can now bind a waiting sensor.

If only the Monitoring Cover is gone, leave the GT machine in place. Select its original MK I and right-click the vacant face with the Configuration Tool. If a cable hides it, aim at the edge of a visible side toward that cable. Check the reported coordinates and face. Within 200 ticks (10 seconds at 20 TPS), sneak-right-click the same spot with one of these items.

- **LV Monitoring Cover** — when the tool offers reconnection, leave the tool in its hotbar slot and switch to a spare. GregTech installs one cover. The MK I reuses the reserved slot and waits for a new powered poll.
- **Configuration Tool** — release just the empty face's reservation. This also works when the cable has no route to the MK I.

The repair checks the same machine, vacant face, owner, edit access, original offline declaration and live cable or controller before placement. A miss or changed route cancels the repair. Inspect again to retry. If the route changes during placement, the fitted cover stays on the machine. Inspect it with the tool to reconnect it once the path works.

At capacity the tool first looks for a live isolated member or an alternative route. If neither qualifies, it checks up to eight offline candidates of the requested kind for a loaded, editable empty site, plain wall or vacant cover face within eight blocks. You can also approach a known site directly. The server rechecks the owner, MK I, access, range and original declaration. Releasing a slot from a neighboring support requires loaded air with no tile. A missing cover on an intact machine requires GT5's explicit `CoverRegistry.NO_COVER` on the same owned host. Unloaded chunks are skipped. No items or EU are returned.

Back up the stopped world before recovery. If a Data Cable, terminal or Monitoring Cover was replaced at the same location just before a crash, select the original MK I and right-click the replacement with the Configuration Tool. Start at the controller end of a broken route. When the tool reports an old link, sneak-right-click the same block or cover face within 200 ticks (10 seconds at 20 TPS). Use the edge pointing to the cover if a cable hides it. A missed confirmation on a neighboring endpoint or another cover cancels the request. Inspect again if needed.

The server rechecks edit access, the same owner, an offline reservation with matching type and ports, a free new UUID and the same reachable feed. For covers it checks the installed UUID on that exact face of the owned GT machine. Other faces keep their links. The swap occupies one slot even at capacity. It clears old readings and requires a new sample.

GT can keep a Monitoring Cover inside a machine [removed with a wrench](#removing-equipment-in-survival). Link recovery does not restore energy. If the save still lists the cover at its old location, you can transfer the link directly when that space is empty, filled by an ordinary wall or occupied by a GT machine of yours with the old face vacant. Leave the old slot reserved while you do this. Stand within eight blocks of both positions. Select the original MK I, then right-click the installed cover on its new machine site. Check the old coordinates and side before you sneak-right-click the same face within 200 ticks.

The owner can move one offline link at a time. Both chunks must be loaded and editable. The same cover must occupy the same side on the new host. Replacing the old block, changing its metadata or swapping the GT machine between clicks cancels the move. At a machine the tool verifies ownership and checks the old face is bare. Other covers remain installed. A duplicate of the moving UUID or an unreadable Monitoring Cover on another face of either machine prevents the transfer. The new face must be free in the registry and still reach the same cable or MK I. Confirmation reuses the sensor UUID and slot, even when all 32 slots are taken. An ordinary bind or automatic rejoin cannot move a reservation.

If the registry remembers a terminal where the world has a Data Cable, or the reverse, the tool names the change before confirmation. Only a real, unbound cable or terminal on that same block can request this repair. Both must use all six ports. The selected MK I must have room for the new type both when offering and confirming the change. The old reservation is released only on success. A terminal ends the path, so downstream devices need a separate cable route.

If you placed a Data Cable or Industrial Terminal where the machine used to be, select the original MK I. Choose what to keep before confirming with the Configuration Tool.

- **Keep the sensor on an existing route.** If the moved cover already faces the connected network, right-click the cover. Confirm the old coordinates and face by sneak-right-clicking that cover within 200 ticks. The link follows the cover. The block at the old site stays unbound. It must belong to you and have an unused UUID. If several links remain, all must be offline sensors on the same network. Once the site is clear, right-click the new block to connect it normally.
- **Connect the sensor through the new cable.** If the carried cover faces your unbound Data Cable on its former site, right-click the cover at its exposed edge. Check that the message names the cable coordinates and the correct cover side. Sneak-right-click the same cover within 200 ticks. This connects both, keeping the sensor slot and spending one cable slot. The old site must have just that one offline link. The cable must have one reachable input from the selected MK I or a connected cable. A changed route, replaced tile or failed access check cancels the entire move.
- **Give up the old sensor slot.** Right-click the new block instead. Check the old Monitoring Cover face in the message. Sneak-right-click the same block within 200 ticks to free that slot and connect the block. A second saved face, even on a different network, blocks this action.

All three actions require edit access to all six faces of the old site and a reachable feed at the destination. The old reading is discarded. No cover item or EU is returned.

If an owned GT machine now stands where the MK I expects a cable or terminal, leave the machine in place. Select the original MK I and inspect the Monitoring Cover facing the live line. Check which slot the tool offers to release. Sneak-right-click the same cover within 200 ticks. The server checks the same loaded machine, access to all six sides, the installed cover, a reachable connection and a free sensor slot again. Only the selected face joins. A cover ends the line, so route a separate cable to any downstream devices.

If the machine has no covers, select the original MK I and right-click the machine with the Configuration Tool. Check the missing cable or terminal and its coordinates. Sneak-right-click the same face within 200 ticks to free that slot. The machine stays in place and the owner can use the slot elsewhere. The server checks the same offline declaration, machine, owner, all six empty cover slots and edit rights again. This action gives no items or EU and creates no binding.

If the registry still remembers the original MK I, start with the replacement controller. Put an owned MK I on the same block in the same dimension and enable it. After its first tick, right-click it with the Configuration Tool. Confirm the recovery prompt by sneak-right-clicking the same MK I within 200 ticks. The server checks both the installed controller and the saved identity again. A loaded root, another owner, an already registered replacement UUID or malformed data prevents recovery. Normal removal releases the network, so a routine rebuild has no saved links to recover.

Only the replacement tile adopts the offline network UUID. It keeps its own GT buffer and switch state. The occupied position blocks input even before the first tick. On the next enabled tick the usual bounded checks reconnect matching devices. New readings require power. No device is granted, no chunk is forced and no new save format is needed.

### Starting a blocked MK I

After an interrupted save the registry may still list a Data Cable or Industrial Terminal where you now have an MK I. Back up the stopped world. Leave the new controller wired and enabled. With the Configuration Tool, select the original MK I that still counts the missing device. Right-click the blocked MK I. Check the device type and coordinates, then sneak-right-click the same face within 200 ticks. This releases only that offline link. The new controller keeps its own UUID and buffer. It starts a separate network on its next eligible tick. No item or EU is refunded.

If the previous machine left a single offline Monitoring Cover link, inspect the blocked MK I from any side. Confirm on the vacant face named in the preview within 200 ticks. If a cable covers that face, aim at the edge of an exposed side towards the indicated face, following GT's wrench grid. Installed covers on other faces stay in place.

If several covers are gone, select their original MK I. Right-click the **specific vacant face** on the blocked MK I, or aim at its edge. Check the coordinates and side in the preview. Sneak-right-click that same face within 200 ticks to give up just its sensor slot. Repeat for each missing cover. All reserved faces must be vacant and all links must be offline sensors on the selected network. Other installed covers stay in place. The new MK I refuses power while any link remains, including after a restart. A release returns neither a cover nor EU.

If the same Monitoring Cover is already installed on a moved machine, you can keep its slot. Select the original controller, then inspect the **carried cover** at its new site. Check the old coordinates and face. Sneak-right-click the carried cover within 200 ticks. It reconnects to the selected controller.

For several carried covers, repeat this for each one. Each cover must keep its original UUID and orientation. Its face must point toward a connected Data Cable or the selected controller. All reservations at the old site must be offline sensors on that network and their faces on the new MK I must be empty. The tool warns when other links will still block startup. Only the final move lets the new MK I start its own network and accept EU. After a restart, select the original controller again to continue.

The [server check](qa.md#starting-a-separate-mk-i) requires both owned controllers to be loaded, the original selection to be editable and all six sides of the new MK I to be editable. Changing the machine, UUID, owner, target face or any reservation at the old site cancels confirmation. Turning the new MK I off also cancels it. The [recovery of an offline controller](#repairing-an-offline-link) still restores its original network.

### Removal during save failures

In Survival the server checks registry health before a player harvests a Data Cable, Industrial Terminal, MK I or an owned GT machine with a Monitoring Cover. If an existing registry cannot be read, the server cancels the break even on a discharged MK I. Changing stance cannot confirm it. Preserve a complete backup and check the world before restarting. A new world with no registry file still permits normal removal.

After a [write failure](#network-save-warnings), the affected player must wait for GTIE to confirm a successful save. An ordinary edit waiting for its first save does not block harvesting. Retry the original action once the hold clears. A controller that still has links or charge requires a fresh [removal confirmation](#removing-equipment-in-survival).

The same restrictions protect an owner's Monitoring Cover from a sneaking crowbar. GT5 can target an adjacent face from the edge of a bare one. Forge reports only the clicked side, so bare-face crowbar clicks on a monitored machine are also held during the fault. Clicking an installed cover of another type directly retains normal GT behavior. The server requests a GT tile update to restore any cover the client predicted it had detached.

### Configuration Tool during save failures

If your changes [fail to save](#network-save-warnings), the server cancels your MK I selection, repair offers and pending dismantling confirmations immediately. Even if the next save succeeds before you interact again, select the controller and preview the repair again. The previous confirmation cannot authorize a repair or unlink the device. An ordinary edit waiting for its first save still allows further edits.

While the write is pending, sneak-right-click the center of an owned machine face to read its local status. The usual range, permission and four-tick cooldown checks apply. The server refuses link edits and Monitoring Cover placement before GT5 can spend the cover. A held spare at a cancelled repair site stays protected through the original confirmation window. After recovery, reselect the MK I to start a new repair.

If the existing registry cannot be read, the same edit restrictions apply to all players. A machine can still report local energy. Controller information that depends on a verified declaration can be unavailable. Preserve the complete world backup before investigating.

### Network save warnings

If the server cannot write your network changes, GTIE warns you in chat. **Wait for confirmation before restarting.** The server will retry on the next world save. If the problem persists, check server storage and write permissions. The confirmation covers the network registry only.

The server tracks the owners of changed declarations, even after removal of their last controller. It sends one warning per affected online owner, repeats it on login while the failure persists and confirms recovery once to affected owners who are online. Repeated failures during play stay in the server log. Notifications carry no paths or exception text. They expire with this server session.

`MapStorage.saveAllData` opens the destination directly and clears its dirty flag even on failure. GTIE tracks pending membership edits separately. On the overworld `WorldEvent.Save`, after `WorldServer.saveAllChunks` has asked the provider to save chunks, GTIE closes and forces a gzip file in the same directory and uses an atomic move. An I/O failure keeps the edit pending for the next save in this session and logs the error. Unsupported atomic moves have no fallback. After a crash only the published file is authoritative. Ignore orphan temporary files. This protects the registry file alone. Chunk, GT energy, inventory and quest saves are separate, so retain a complete world backup.

## GUI-001k and NET-003f — connecting a terminal

An empty-hand activation that fails to open the window uses the same four-tick cooldown and local owner checks. The server verifies the live terminal, player, dimension, distance and edit permission. It sends a single translation key without positions or telemetry. The lookup never calls the registry creation path.

- A free UUID and position, or a confirmed absent registry file in a new world, allows setup guidance. A locked registry, conflicting identity or foreign owner gives only the generic denial.
- An exact declaration can outlive a controller unload. Wait for a loaded, enabled MK I and rejoin. A controller found at that position must match the expected owner and identity.
- Advise checking the cables only for a loaded, unreachable terminal after traversal completes. A pending cable suppresses this diagnosis until it rejoins. The check reads the existing graph without advancing traversal.

When the owner clicks with the Configuration Tool, the same binding attempt returns its outcome. New blocks need a free slot and a reciprocal connection to the selected controller or one of its reachable cables. Bind from the MK I outwards. An existing offline reservation can rejoin even at capacity. A rejected attempt keeps the original binding and inventory. Selection, edit checks, unbinding and the four-tick limit still apply.

## GUI-001l and NET-003g — recovering an open terminal

Minecraft 1.7.10 calls `detectAndSendChanges` before the interaction check in `EntityPlayerMP`. Both paths revoke the session before sending any recovery message. Only the current ModularUI2 opening for the same local owner, tile, binding, endpoint and saved network qualifies. A loaded controller must still be the original machine. A confirmed split suggests a tool check. A cold controller or incomplete route suggests waiting. No coordinates, rows or automatic reopening follow revocation.

With the MK I selected, use the Configuration Tool on the still-bound terminal. The owner can locate the break using the same evidence as a downstream cable.

## NET-003h

Select the MK I and right-click a still-bound Data Cable downstream of a break. Removing a reachable cable saves its identity and swaps the last complete set of reachable IDs with an empty set. The normal bounded traversal removes every ID reached again, including through a bypass. The tool gives the removed cable's coordinates only for a verified, loaded and disconnected cable or terminal from the previous set. A pending cable, unfinished traversal or new reservation at the break suppresses the location. A second cut or conductor unload discards the old evidence. The probe needs no power, additional traversal, chunk load or saved fields and awards no quest credit.

## NET-003l and NET-003m

Select the MK I and use the Configuration Tool on a new terminal. Only an authorized `NO_PATH` result with a free terminal identity and position can reveal the coordinates of an adjacent unbound Data Cable. Zero or multiple eligible neighbors keep the general path advice. The address tells the owner where to check the end of the line. Earlier cables may still need binding from the MK I outwards. When just the final cable remains, you can [confirm both links on the terminal](#connecting-a-hidden-data-cable).

Inspect a connected Data Cable to see **Ready to bind** after its current links. A direction back to the controller in the finished traversal proves reachability. The tool lists unbound Data Cables and terminals on the remaining sides by direction and type. The first candidate triggers one free-slot count including offline reservations. A full category disappears. The list describes individual options at inspection time. Binding still requires an explicit click and fresh server validation.

Both checks use the six local sides, matching port masks, loaded tiles, the same owner and edit permission on both meeting faces. A live link or a save-wide UUID or position reservation excludes the neighbor. No membership, world data, quest progress or EU changes on inspection. See [Survival placement](qa.md#survival-client-placement) and the [dedicated checks](qa.md#controller-monitoring-cover-cable-and-configuration-tool-smoke-test).

## NET-003aj, NET-004ad and NET-003ak

When a new terminal or an installed Monitoring Cover cannot bind, the tool checks the single loose cable on a matching port. It can now [locate a gap one step further toward the MK I](qa.md#connect-a-terminal-and-cover-through-a-loose-cable). A live feed, an existing usable cable pair or a verified route through another controller takes priority over construction. The missing cable and its neighbor must both fit after offline reservations. The placement check uses the same loaded, editable sites and live ports as [NET-004ac](#net-004ac-and-net-003ag).

For a bound device with no recorded break, the server confirms the split again after checking the route. The first address is the only verified placement site, the second is the loose cable. After placement, both cables exist and the next inspection gives only the binding order. Once the first cable is bound, only the second address remains. Each bind still requires a separate authorized interaction. Neither endpoint needs to be rebound.

## NET-003ah and NET-003ai

After an authorized `NO_PATH` on a loose Data Cable, look for a usable existing cable on the selected network before suggesting another MK I for a verified repair. Otherwise check for [one empty placement site](#net-004ac-and-net-003ag) on an open port. Both the clicked cable and the new one must fit. Offline reservations count toward the limit. After placement, inspecting the same cable gives the normal binding order.

On a bound branch, keep a verified break location or an existing repair route first. If the controller confirms a split with no pending cable rejoin, the tool can identify a single site beside the isolated node that reaches a live port. This needs one free cable slot. The position describes a possible repair without attributing the break to that block. All actions remain manual.

## NET-003ae and NET-003af

At the cable limit, use the Configuration Tool on an unbound replacement. An [isolated cable](qa.md#recover-a-cable-or-terminal-slot) on the selected network still takes priority. Otherwise a completed traversal allows the [single-cable repair lookup](#net-003aa-and-net-003ab) on other owned controllers. It requires one eligible MK I with a free slot, a live feed and an accessible disconnected member. A plain extension cannot qualify. Select that MK I explicitly and bind the replacement.

To [repair a two-cable gap](qa.md#repair-from-either-side-of-an-isolated-cable-branch), select the MK I or probe its connected cable next to the first replacement. A direct repair takes priority. Otherwise the tool checks up to six sides for a single accessible loose cable beside the first. The second cable must reach a confirmed split and have no direct feed from this network. The message gives the first direction and the second position in binding order.

Both cables need available identities and positions, two free slots and reciprocal ports. The server checks loaded tiles and edit rights on both faces of each join. A pending cable or a protected far join suppresses the repair address. These lookups run only on interaction and never change selection, bindings, traversal budget or EU. The existing manual bind still validates each action.

## NET-003ad and NET-004q

When the selected MK I has four terminals or 32 sensors, the Configuration Tool first looks for an isolated member of the same type. If that check finds none, a new terminal or installed cover can [identify another owned MK I](qa.md#switch-between-owned-controllers) with room. The message names the exhausted limit and the alternative route. The owner must select the other controller and bind each block explicitly.

`bindAdjacent` can report `FULL` before traversal completes. Require `readyController` on the selected network before looking for an alternative. Reuse the [direct and one-cable checks](#net-003ac-and-net-004p) on the new network, including capacity for both the endpoint and any loose cable. Multiple eligible controllers, reservations on the target or denied access suppress the address. A cover contributes only its installed face. The lookup never changes the current selection, frees a reservation or moves a reading to another network.

## NET-003ac and NET-004p

After a failed bind with `NO_PATH`, the Configuration Tool can [guide the owner](qa.md#switch-between-owned-controllers) to another MK I through one unbound Data Cable. A terminal needs one eligible adjacent cable. A Monitoring Cover uses only its installed face. The hint gives the MK I position first and the cable position second. Select that controller, bind the cable and retry the original endpoint.

The registry returns positions for a single eligible route. A direct feed takes priority and two direct choices stop the search. For an indirect route the [existing lookup](#net-003s-and-net-003t) checks both slots, both joins, owner, reachability, live access and reservations. If the selected network can already accept the cable or offers a two-cable order, keep its guidance. Ambiguous or blocked routes give no controller address. Inspection keeps the selection and bindings, consumes no EU and takes no sample.

## NET-003aa and NET-003ab

When the owner uses the Configuration Tool on an unbound terminal or Data Cable, the selected MK I gets the first binding attempt. On `NO_PATH` the server checks up to six reciprocal contacts in the registry. A candidate needs a finished traversal, a loaded conductor, space including offline reservations and permission to edit the MK I and both meeting faces. See [NET-003ad](#net-003ad-and-net-004q) for the separate terminal limit case.

For a terminal, the owner can select the single eligible MK I and bind the terminal. For a cable, an alternative MK I must also have a confirmed split on another port of that cable. The [existing repair check](#net-003v-and-net-003w) verifies the live target and both faces of the far join. A plain extension gives no repair hint. Multiple qualifying controllers suppress the address, even when each route would work. Multiple contacts to the same controller count once.

The tool sends only the MK I position. It retains the current selection, makes no reservation and spends no EU. A subsequent manual selection and bind recheck permissions and connectivity. See the [game checks](qa.md#switch-between-owned-controllers).

## NET-004n and NET-003z

After selecting the wrong MK I, use the Configuration Tool on the edge beside a bound Monitoring Cover, a Data Cable or a terminal. On a rejected binding attempt the server looks up the exact declaration by owner, UUID, position, type and ports. A different MK I must serve that network and allow edits on all sides. The server checks the live tile or installed cover and requires a completed, connected path before returning only the controller position. Offline reservations, disconnected paths and denied access retain the generic refusal. Sneaking never requests a controller address.

## NET-004o

For an unbound cover, a verified `NO_PATH` response or [full sensor list](#net-003ad-and-net-004q) can lead to a suggestion to switch. A direct suggestion requires a reachable cable or controller of another owned network with room for the sensor. The indexed lookup checks edit access at the controller and both meeting faces. For an unbound cable see [NET-004p](#net-003ac-and-net-004p). Neither [lookup](qa.md#switch-between-owned-controllers) selects a controller, transfers a binding or polls a machine. The owner must select the indicated MK I and use the tool again.

## NET-004m

Before selecting an MK I, use the Configuration Tool on the machine edge beside an unbound Monitoring Cover. If there is no direct feed, the [initial lookup](#net-003al-and-net-003am) starts at the cable facing that cover. The matching sensor and cable slots must be available. Terminal capacity does not affect a cover. Select the suggested MK I explicitly, then bind the cables and cover.

## NET-004l

When all 32 sensor slots are reserved, trying to bind another Monitoring Cover can identify one isolated cover by machine coordinates and localized face. The hint uses the [same bounded lookup](#net-003x-and-net-003y) as cables and terminals. Each cover has one port. A connection on a different face of the same machine does not disqualify it. A reciprocal declaration facing the cover, even offline, blocks the suggestion.

The selected MK I verifies the registry, loaded host, owner, installed face, cover UUID and live binding after the edit checks. To free a slot, sneak-right-click the edge beside the suggested face with the Configuration Tool. Release Sneak and retry the original cover. The two interactions use the existing server checks and leave the covers installed.

## NET-003x and NET-003y

When an authorized binding attempt returns FULL, the Configuration Tool may give the position of an isolated cable or terminal of the same type. The owner can inspect it, reselect the MK I, sneak-right-click the center of the isolated block to unlink it, then retry the original block. No automatic release, remote edit or item transfer occurs.

The MK I tracks members without reciprocal contacts as declarations are added or removed. A removal rechecks only the former neighbors. Saved declarations rebuild this index on load. A reciprocal neighbor counts even while its chunk is unloaded. A dirty graph, an offline controller or an unauthorized actor cannot supply an address.

One refusal checks at most eight loaded candidates of the requested kind in isolation order. The tool requires edit access on all six faces, a matching live tile, owner, binding, UUID, position and ports in the selected registry. If neither an isolated member nor an [alternative route](#net-003ad-and-net-004q) qualifies, the tool checks for a [nearby empty site](#repairing-an-offline-link) before reporting a full network. No chunk loads, traversal steps, polling, save fields or new packets are required for this lookup.

## NET-003v and NET-003w

With the original MK I selected, probe a still-bound cable on the isolated side. A known cut takes priority. Otherwise the cable uses the [same repair checks as a terminal](#net-003u-and-net-004k) and keeps its list of accessible connections. Bind the indicated replacement nearest the controller first. Probe again for the remaining position.

From the live side, select the MK I or probe a connected cable. The tool marks a bindable cable that would restore a link to an isolated member of this network. It checks the input and at most five other faces of each candidate against the current graph. Both joins require reciprocal ports, edit access and live identities. A protected far join leaves only the ordinary expansion option. A pending cable suppresses repair guidance. This preview neither reserves a slot nor changes the graph, advances a quest or spends EU.

## NET-003u and NET-004k

Select the original MK I and use the Configuration Tool on the disconnected terminal or the edge beside the installed Monitoring Cover. A confirmed [cable break](#net-003h) keeps its existing message. When there is no recorded position, the owner may see a proposed repair. Bind the indicated cables in order from the MK I. After the first binding a fresh probe can point to the remaining cable. Reopen the terminal or wait for a new paid reading from the same face. Neither endpoint needs rebinding.

The server verifies the live endpoint against the selected network and its exact declaration. An unfinished traversal or a pending cable blocks route advice. The cover contributes only its installed face. The terminal needs a single eligible neighboring cable. A direct feed takes priority, otherwise the [two-cable checks](#net-003p-and-net-004j) apply. Only cable capacity matters because both endpoints retain their reservations. An unavailable or ambiguous route gives no positions. The suggestion uses current connections and never becomes evidence for the diagnosis quest. No new packet, save field or per-tick search.

## NET-003al and NET-003am

The first tool click on a new terminal or unbound Monitoring Cover now gives the owner the controller position and the cable positions in binding order. A direct connection still shows only the MK I. Existing bindings and attempts to switch an already selected controller keep their own checks.

The registry checks six indexed contacts at each of three possible points, starting at the endpoint. Only if there is no usable feed at the cable beside it can the initial lookup inspect a second loose cable. Multiple usable controllers at the same distance stop the search. Each loose step requires one accessible candidate with matching ports, distinct identities, loaded owner tiles and no offline reservation. The network needs room for the endpoint and all outstanding cables. The second cable is requested lazily. No click in this lookup changes the selection, binds a node or advances a traversal.

## NET-003s and NET-003t

After selecting an MK I, use the Configuration Tool on a terminal with two unbound cables in the way. The ordinary [terminal hint](#net-003l-and-net-003m) identifies a single adjacent cable. If only one more cable can link it to the selected network, the tool gives both positions in order from the MK I and can [connect all three](#connecting-a-hidden-data-cable) on confirmation. The [two-cable checks](#net-003p-and-net-004j) apply, including two available cable slots and three distinct node identities. Otherwise the owner still gets the existing advice about the last accessible cable or the generic path message.

Before selecting a controller, use the tool on a new terminal with one unbound cable next to it. A direct controller lookup takes priority. Two eligible direct controllers stop the lookup. With no direct match, the owner can locate one eligible MK I through a single adjacent unbound cable. The server checks the terminal and cable ports and permissions, then at most six indexed cable contacts. Both the terminal and cable must fit, including offline reservations. The same MK I reached twice counts once. The owner still selects it in person. Neither hint changes a binding, spends EU, advances the traversal or loads a chunk.

## NET-003p and NET-004j

Select an MK I, then try to bind the second of two new cables. On an authorized `NO_PATH` the Configuration Tool names the first cable if it is the only neighbor that can complete the connection. Trying the Monitoring Cover facing the second cable instead gives both positions in order from the MK I. With a unique eligible feed you can [confirm both cables and the cover together](#connecting-a-hidden-data-cable) from that edge.

The tool checks for two free cable slots, including all offline reservations. It looks at most six ways out of the second cable and six possible inputs per candidate. The input must match a loaded conductor in the selected MK I's finished traversal. Both ends of each join require matching ports and edit access. The two cables must belong to the owner and have distinct, unreserved identities and positions. The cover also needs a free identity and face. A direct connection, ambiguous choice or unavailable route leaves the existing advice intact. A cover can always indicate the block touching its face. No preview binds a block, advances traversal or reads telemetry.

## NET-003o

The cable's **Ready to bind** list can also point to a Monitoring Cover. The direction is from the cable to the machine. Only the opposite machine face can meet that cable. The server checks the GT host, its owner and the installed face UUID through the same adapter used when binding. Another MK I is never a candidate. Both meeting faces need edit access and the sensor needs a free UUID, a free face and room among the MK I's 32 declarations. No energy reading is taken. To finish, use the tool on the machine edge by the cable.

## NET-003q and NET-003r

With no selection, right-click a new cable, terminal or installed Monitoring Cover. The server checks the saved index at up to six adjacent contacts. Only a reachable conductor with an editable reciprocal connection to the new node can identify an eligible MK I. Check the live controller and all its faces, ownership of both ends, free capacity including offline reservations and the new node's identity and position. Two contacts on one network give one address. Zero or multiple eligible networks leave the ordinary selection prompt. The lookup does not select, bind, load chunks, spend EU or advance the topology traversal.

Selecting the MK I still reports free slots. Once the network is ready, the same message lists eligible direct neighbors by type and side. Only an installed sensor facing the MK I qualifies as a cover. Both messages reuse the existing localized chat components. A separate interaction rechecks permission and performs the binding.

## NET-003n

Without a controller selected, right-click a connected Data Cable, terminal or machine edge by a Monitoring Cover with the Configuration Tool. The owner gets the MK I coordinates and must still select it in person. This works even when the MK I has run out of EU. Sneaking never performs the lookup.

The server matches the exact node in the registry and the live binding, requires a completed route and checks the loaded controller. With no selected controller face to reuse, a denied edit on any controller side suppresses the address. Unloaded or mismatched members, splits and pending traversals retain the ordinary selection prompt. The lookup cannot advance traversal or restore a binding.

## NET-003k

Each visible connection in the [cable probe](#net-003i-and-net-003j) now pairs the local direction with the verified neighbor kind. The owner can distinguish a cable continuing the line from a machine cover or terminal that ends a branch. Only a reciprocal neighbor that passed both edit checks and the live identity check contributes a localized chat component. The controller direction remains a separate hint. This uses the existing snapshot and sends no neighbor addresses or identities.

## NET-003i and NET-003j

Select the MK I and use the Configuration Tool on a bound cable. The private [probe](#net-003c) now lists local connections even when the MK I is unreachable from that cable. Each direction must match both port masks and a loaded declaration in the same network. Check edit access on both meeting faces, then check the live controller instance, bound cable or terminal identity, or exact linked Monitoring Cover on the opposite side. A protected connection and an absent connection look alike. The [break location](#net-003h) is independent of the list.

The first time the existing breadth-first search discovers a cable, record the face back to its predecessor. Equal-length paths follow the existing face order. Terminals and sensors never conduct. Clear the directions with reachability on every invalidation. Show a direction only after traversal finishes and only if that first hop passed the local visibility checks. This records at most 256 transient directions per network. Inspection looks at six sides without starting another traversal, polling a sensor, loading a chunk or consuming EU. Use the tool again after a topology change.

## GUI-001a — Industrial Terminal MK I

The [Survival client check](qa.md#survival-client-placement) uses Minecraft 1.7.10 `KeyBinding.onTick` for the hotbar and Use keys. It sets the viewing angles and checks the ray trace before each use. Minecraft handles the click and held-stack cleanup. `PlayerControllerMP.onPlayerRightClick` synchronizes the selected slot and sends the normal `C08PacketPlayerBlockPlacement`. The integrated server checks each `PlayerInteractEvent` against the local owner's UUID, slot and target. The client must receive a page through the `telemetry` sync handler of the current ModularUI2 container.

The adjacent cable hides the macerator's north face. The client targets the top face at local X = 0.5 and Z = 0.125. In GT5-Unofficial 5.09.54.265 this selects NORTH through `GTUtility.determineWrenchingSide` even after packet quantization. `KeyBinding.setKeyBindState` drives Sneak for installation. The integrated server verifies the stance on installation and each binding attempt, the installed face, consumption and binding. After the second opening the test checks the decoded row and reads the current ModularUI2 `TextWidget` keys for position, status and EU. This checks the text supplied for drawing. Pixel layout and clipping still require visual QA.

`SurvivalPowerSmoke` keeps the server container open while the client tracks the same window and nonce. In the idle control the server uses `injectEnergyUnits` once on the MV Macerator so its balance stays nonzero even when the network stops. The MK I receives power only from an adjacent GT buffer. The test checks the cell, buffer and controller balances every tick using the [GT5 losses](#net-002b) for direct contact. Five 128 EU packets fund 40 ticks. Each paid snapshot must match the current GT tile and scheduler tick. The client counts distinct decoded pages, since multiple frames can display one response. After depletion both fields must return to -1 and the EU label must go blank.

In the [recipe run](qa.md#running-the-macerator-in-the-open-terminal) the server precharges the macerator with 32 separate 128 EU inputs. The MK I gets its own 32 packets from the buffer. `SurvivalRecipeSmoke` inserts one block into the GT input slot and checks each processing tick against the pinned `MTEBasicMachine`. GT starts the recipe before its first energy debit, stays active on the final debit when it writes the output, then clears the active flag on the next tick. The test compares the output stack with the unified Nether Quartz dust and verifies that the remaining 960 EU disappear from the terminal when the controller stops.

The [filter run](qa.md#filtering-a-running-machine) finds enabled ModularUI2 buttons by their current `IKey` overlays. `SurvivalFilterSmoke` calls `ButtonWidget.onMousePressed` and `onMouseRelease`. Several state changes in one tick must produce one acknowledged selection. Two separate decoded pages must show no matches while the machine runs. Reset must restore the live row on the next acknowledgement. The test then focuses the live `TextFieldWidget`, enters a missing coordinate via `onKeyPressed`, corrects it and combines it with the ACTIVE filter. It verifies the text of all 48 sensor cells during edits and checks the same window and nonce through both resets.

The [two-page run](qa.md#searching-across-two-pages) keeps the same initial owner and window checks. `SurvivalPageNetwork` adds one binding per tick in loaded chunks using GT cover placement and the MK I binding methods. The test feeds the MK I 9376 EU through GT input over 75 ticks, enough for 586 paid ticks. It verifies the one-EU boundary for the MV space warning. `SurvivalPagesSmoke` uses the enabled navigation buttons, search field and reset button. It reads the target X from the second decoded page and compares every visible cell with the expected placement. Navigation can retain the previous confirmed page until acknowledgement. Editing the query must hide that page immediately.

The [interruption run](qa.md#interrupting-terminal-updates) uses the original `TerminalUI.Opening.session`. At server tick START with LOWEST event priority, `SurvivalInterruptionSmoke` runs after the telemetry clock advances and before ModularUI2 checks the container. It consumes each due send through `TerminalSession.send` with a local decoder. The session advances its normal four-tick deadline, so no page is sent to the client in that slot. The client observes the real timeout and releases the test flag. The original container delivers the next update. The fixture runs without BetterQuesting and makes no changes to the production protocol or clock.

The [stale sample run](qa.md#delaying-sensor-polling) leaves the terminal session and its four-tick sends alone. At server tick END with HIGH priority, `SurvivalStaleSmoke` calls `TelemetryScheduler.cancel` on the single test network before `GtieMod` drains the queue. This also cancels pending rejoin work, so the test starts with all nodes connected. The controller stays powered and the GT machine continues processing. Every deferred tick checks the sample age against the server clock and the real machine debit. Outside this window the usual fresh-sample checks apply. This test simulates delayed sampling without generating server load.

`gtie:industrial_terminal` is a passive endpoint. The terminal and cable share placement, unload, removal and identity validation. Their NBT keys are distinct (`gtieTerminal` and `gtieCable`, both v1). The save registry already supports terminal declarations. The tool binds a maximum of four per MK I and never traverses a terminal. The four horizontal sides show a screen. The top and bottom show vents.

ModularUI2 2.3.94-1.7.10 uses `GuiManager` and `UIFactory` for both local activations and client opening requests. Only a server block interaction supplies an authorized opening. Wire data cannot select a target. Each server container checks the living player, world, owner, edit rights, distance to the block center, exact tile, membership, binding and connected MK I. Loss of access invalidates that opening. Registering an empty `PlayerSlotGroup` prevents the default 36 inventory slots. The panel has no machine actions. Client widgets live in `TerminalView`.

Only the player's current container sends a page, at most once every four server ticks. A navigation request contains an opening nonce, next sequence and page index (17 bytes). The callback buffers one bounded request for validation on the server tick. The response has an 18-byte header, up to 16 rows of 30 bytes and up to four optional records for MK I power (3 bytes), position (12), slots (5) and measured flow (3), for a maximum of 521 bytes before ModularUI framing. Rows carry coordinates, face, state and a 16-byte payload. The server revalidates loaded sensor identities and uses cached readings without extra telemetry polls. Ordinary ACTIVE and IDLE rows carry two signed 64-bit EU values. Low starting charge uses the tagged layout described above. Other states render blank EU and use two -1 sentinels unless tagged for diagnostics. The nonce separates windows and the sequence rejects replay. Neither grants permission.

The [telemetry task](questbook.md#terminal-telemetry) checks the current `ModularContainer.getGuiData()` against the server opening. With its optional listener enabled, a bound poll reads `getProgress()` and `getMaxProgress()` for a `RecipeMapWorkable` with a non-null map. GT5 `MTEBasicMachine.onPostTick` clears both on output and can set progress to -100 on an energy stall. An unsupported progress read preserves ordinary EU telemetry. Per-opening observation retains at most 16 sensor references and sample ticks between sends. It adds no polls, packets or saved fields.

For [cable diagnosis](questbook.md#cable-diagnosis), `NetworkTile.invalidate` removes an exact registry match before detaching. `onChunkUnload` only detaches. Removing a reachable cable from a powered, fully traversed graph records at most 32 previously reachable sensors. The next completed traversal drops unaffected candidates. Only a verified DISCONNECTED row handed to ModularUI can mark the corresponding break as observed. The owner may leave the terminal for the repair. A later accepted cable reading for that sensor consumes the observation. The controller receives at most one recovery callback per poll. No second traversal, chunk lookup or packet is required.

For [eight machines](questbook.md#eight-machines), the paid cable callback also checks for at least eight sensors. A controller can have at most six direct neighbors, so eight distinct hosts always involve a cable. Only an unfinished, unlocked owner task triggers the position check. Scan up to 32 cached sensor snapshots, then verify identities in loaded chunks only if eight different positions qualify. Stop at the eighth verified host. The checks spend no additional telemetry slots and leave the poll cursor unchanged.

## NET-004s and NET-004t

Sneak-right-click the MK I with the Configuration Tool to see how many different machines currently report toward the [eight-machine target](questbook.md#eight-machines). The owner diagnostic uses the same distinct positions, snapshot age and loaded cover verification as the expansion task. It stops at eight, works without BQ and never fires the task. An empty cache, a topology rebuild or a stopped controller gives 0/8. Earned completions persist.

Select the MK I and right-click the edge by a linked cover. If that face has no reading, the tool checks the existing linked-face list for the first fresh ACTIVE or IDLE reading in Forge direction order. Only another editable face on this host and controller qualifies. The message identifies that face and its state alongside the original fault. It never substitutes the other face's EU. Neither diagnostic polls a machine, spends energy, loads a chunk or changes a binding.

## NET-004u through NET-004y

Below 8/8 the running MK I can name one machine missing from the live count. In declaration order, group up to 32 cached snapshots by host. A fresh face, an unloaded face or a pending first sample excludes the whole position. Check edit access on all sides, ownership and each installed cover’s identity and binding before showing the first affected face and its state. A failed check skips the machine. Dirty topology suppresses the lookup.

The Configuration Tool keeps only the last reported sensor UUID in its per-player session for this lookup. Repeat the diagnostic to start after that host and wrap once. Each request rebuilds the candidates and checks access again. A missing cursor, another network or a previous host that has recovered starts the search at the beginning. A diagnostic with no result clears the cursor.

For a confirmed cut beside that face or one intact cable farther along, check the cable limit, reservations, access and a live input from this MK I. The intermediate cable must match its loaded tile, owner, binding and reciprocal ports at both joins. Only the recorded cut determines the direction at a junction. In air, show where to place and bind a Data Cable. For a loose cable, check its actual owner, ports and identity before recommending just the bind.

Power loss clears break observations. Once power returns, the server can still check the single position facing the cover for an existing loose cable with a live input. The owner performs the repair locally. Inspection neither marks a break observed for BQ nor changes the selected controller.

## NET-004af

When the verified loose cable at a silent cover lacks a direct feed, the MK I can now report a route through one more cable. As in [first cover setup](#net-004ae), prefer an existing cable to a placement. Check both slots, permissions and reciprocal ports, then confirm the split again before showing both actions. This identifies a usable repair even without a recorded cut. An empty block at the cover still needs a recorded break for placement advice. A pending rejoin, a protected join or competing upstream sites suppress the two steps.

## GUI-001i and GUI-001j — missing readings and cover faces

Right-click All states to select No reading. This includes every state except ACTIVE and IDLE. Even an empty buffer can give a valid reading. The row keeps its specific state and diagnostic. The adjacent face button cycles through all faces and the six localized side labels. Both buttons support left and right clicks. Editing coordinates retains both filters. Reset clears all three selections.

Use matching builds. The low four bits of the selector retain 0 for all states and 1–9 for the original single states. Value 10 selects missing readings. Value 11 selects sensors with a confirmed cable location. Values 12 and 13 select Empty buffer and Lowest charge. Value 14 selects Nearest first. Value 15 selects 2+ covers and uses the last available filter code. The high four bits hold 0 for all faces or 1–6 for DOWN through EAST in Forge order. All other values are invalid. Older servers reject the new selections. Row encoding, update interval and authorization are unchanged.

## GUI-001y and NET-004r

Right-click All states five times for **2+ covers**. For each of at most 32 declared sensors the server checks the six face slots at that position in the authorized network’s index. An unloaded reservation still occupies its face. Unlinked covers and faces on other networks do not qualify. Coordinate and face filters narrow the result before pagination. Each row keeps its own verification, reading and cable diagnosis. Unlinking the penultimate cover removes the remaining singleton from this view on refresh.

When selecting the MK I with the Configuration Tool, each controller, cable and terminal occupies a separate position. Subtract these blocks from the indexed position count to get distinct sensor hosts. If the number of reserved sensors exceeds that count, show the owner both the host count and the difference. Neither operation loads a host to count its covers or uses extra telemetry polls. The [expansion quest](questbook.md#eight-machines) still requires fresh readings from distinct machines.

## GUI-001u and GUI-001v

Right-click All states four times for Nearest first. The reference point is the authenticated terminal block. After the coordinate, cover face and identity checks, the server orders ACTIVE and IDLE rows by squared three-dimensional distance before taking up to 16 rows. Ties retain binding order, including multiple faces on a machine. A live reading with zero storage qualifies. A stale sample does not. Sorting uses at most 32 rows and requires no extra world reads or polls.

Hover over a live row's coordinates for directions from the player's feet and the full cover side. The [offsets](#gui-001t--local-directions) follow world axes. The tooltip uses only the current row matching the drawn position and side. Changing pages, editing filters or losing fresh telemetry clears the guidance. Copy and focus retain their existing rules.

## GUI-001w and GUI-001x

Hover over the MK I charge to see free cable, sensor and terminal slots. Each authorized update uses the same declaration counts as the Configuration Tool. A filtered result of zero leaves the limits unchanged. Unloaded sensors retain their slots. Right-click the header when those reservations are shown to list unloaded sensors across the network. Right-click reset to return to the previous search and page. This uses the existing UNLOADED query and return history. Only the Configuration Tool can explicitly unbind a cover.

Page index bit 4 requires both the position and power records. After the position, a big-endian short holds the free cable count. Three bytes hold free sensor slots, free terminal slots and the number of unloaded sensors. The open terminal always takes one slot. Reject inconsistent counts, impossible row totals and wrong lengths. Unmarked pages clear the counts. Use matching builds on both sides. No saves change.

## GUI-001s — locating the controller

The owner can hover over the MK I balance and left-click to copy the controller's signed X Y Z, including on an empty or filtered page. The server takes the position from the root of the authenticated network in this dimension. The opening is tied to the same terminal binding and controller instance. Every send still requires the current authorized container, the live connection and the loaded root. No client lookup, extra request, chunk load or saved state is needed.

Page index bit 5 adds three signed big-endian integers after the MK I balance. It requires bit 6 and a valid power record. Reject wrong lengths and positions outside Minecraft 1.7.10 block bounds (−30000000 through 29999999 horizontally, 0 through 255 vertically). Older packets without bit 5 clear the location. Use matching builds since older clients reject the new marker.

ModularUI2 rebuilds the tooltip while hovering. The header shares the position cell's clipboard handling. On left-click the current container and acknowledged address must still match the displayed location. Page turns, pending filters, pending returns and connection timeouts block copying, even between frames.

## GUI-001t — local directions

Both the MK I header and a confirmed cable break show block offsets from the player while their addresses are available. The client floors X, Z and the feet height used by Minecraft 1.7.10 (`boundingBox.minY`). It subtracts these from the target block on each tooltip build. West and north decrease X and Z respectively. Ignore axes with zero distance and show 0 in the same block. The directions use world axes, independent of camera rotation. They require no extra packets or path search. The clipboard continues to receive absolute coordinates only.

## GUI-001q and GUI-001r

Right-click All states twice for Empty buffer or three times for Lowest charge. Both modes keep the address and face filters. The server uses only verified ACTIVE or IDLE samples with positive capacity. Empty buffer requires exactly 0 EU, even if a small positive charge would display as 0%. A fresh sample after a refill removes the match. No reading still includes sensors without power or with expired data.

Lowest charge orders all eligible sensors by stored EU divided by capacity before slicing the requested page. Equal fractions retain declaration order. The comparison uses exact integer cross products with a BigInteger fallback for overflow. Each update sorts at most 32 temporary rows, sends at most 16 and records quest observations only for the sent page. The two modes reuse scheduled GT samples and leave the saved order unchanged.

## GUI-001b — terminal search and diagnostics

ModularUI2 invokes `TextFieldWidget.onTextChanged` synchronously when its handler inserts or deletes text. `Search` calls the superclass to keep the local value current, then selects the new coordinates in `TerminalFeed` immediately. This hides the prior page even when the field changes between ticks. `Search.onUpdate` also catches changes on focus loss and remains the only place that sends a search request through `PageSync`. Typing several characters and choosing a state during one tick yields a single combined request.

The client uses ModularUI2 2.3.94-1.7.10 `TextFieldWidget` with a local value, a 32-character cap and a restricted pattern. No generic text sync handler or server widget is involved. `TerminalView` owns the widgets and dynamic status tooltips. `TerminalFeed` coalesces new edits, permits one outstanding request per window and spaces sends by at least 200 ms. A page turn after an early reply waits for the next allowed send. The client holds one target and hides row actions until acknowledgement. A filter change, a timeout or a page disappearing cancels an unsent turn. Awaiting results for a new query hides the previous rows. After five seconds without a valid update the view hides readings until the same window resumes. This local timeout is separate from the server's STALE state for readings older than 100 ticks.

Queries preserve the 17-byte navigation request and the same response format. A query uses the same nonce and next sequence followed by a negative length tag, one selector byte for state and face and 0–32 ASCII bytes. The complete query is 18–50 bytes before framing. The tag prevents a truncated query being interpreted as navigation. The callback retains one message. The server tick rechecks authority and validates length, sequence, state and characters. Three complete signed integers match the entire displayed X Y Z address after normalizing spaces. Shorter fragments keep literal substring search. Only digits, spaces and a minus sign are accepted.

A query change starts on page one. The server filters up to 32 declarations before pagination, skipping face and coordinate misses and checking the live identity of loaded matches before applying the state filter. An unfiltered page still checks at most 16. Both paths read cached samples, skip world access for offline sensors and send at most 16 rows. A shrinking result clamps navigation to its last page. Searches and filter choices are per opening. No registry, NBT or machine settings change.

## CONTENT-001d

In NEI, search `%gtie` to see all seven network parts, `%gtie.lv` for the first four recipes below or `%gtie.mv` for the remaining three. Hover an output and use the NEI recipe key. The client plugin registers two subsets via `API.addSubset`. The controller uses the GregTech machine stack with metadata 29300, so the set includes that machine alongside the six GTIE items and blocks. GregTech supplies the Assembler pages. No additional recipes or handlers are registered.

The development classpath resolves NEI 2.8.160-GTNH with CodeChickenCore 1.4.21. GTNH 2.9.0 ships NEI 2.8.171-GTNH with CodeChickenCore 1.4.22. Replacing NEI alone in development stops Forge at the minimum CodeChickenCore version check. The [recipe screen test](qa.md#finding-the-seven-network-recipes) passed on the RU development client with both pack versions supplied as dev JARs. Full-pack material sourcing remains open.

## CONTENT-001a

All seven recipes use the existing GT Assembler. Each row is one batch at its native tier. No fluid is required. Leave the circuit selector empty unless indicated.

| Output | Consumable inputs | Selector | EU/t | Ticks | EU per batch |
| --- | --- | --- | ---: | ---: | ---: |
| 2 Data Transceivers | 1 LV circuit, 4 fine copper wires, 1 steel plate | — | 30 | 100 | 3000 |
| 8 Data Cables | 4 bare 1x copper wires, 2 rubber plates, 1 transceiver | — | 30 | 80 | 2400 |
| 1 Monitoring Cover | 1 LV sensor, 1 transceiver, 2 steel plates | 11 | 30 | 120 | 3600 |
| 1 Configuration Tool | 1 LV circuit, 1 LV sensor, 1 transceiver, 2 steel plates | 12 | 30 | 160 | 4800 |
| 1 Control Processor | 2 MV circuits, 2 aluminium plates, 4 fine copper wires | — | 120 | 200 | 24000 |
| 1 Industrial Controller MK I | 1 MV hull, 2 processors, 2 transceivers, 1 MV sensor, 2 insulated 1x copper cables | — | 120 | 400 | 48000 |
| 1 Industrial Terminal MK I | 1 MV hull, 1 processor, 2 transceivers, 2 glass plates | — | 120 | 200 | 24000 |

The cover consumes a subset of the tool ingredients. GT accepts extra items in the input slots. To avoid ambiguous matches, select 11 or 12 in the machine's configuration slot. These are zero-count GT integrated circuits. The tool still consumes its separate LV circuit. The selector settings are a technical default. On the development classpath, setting 1 also matched three unrelated 7 EU/t recipes with null outputs. Keep the unique-match check in the dedicated test. Ingredient quantities, EU/t and times follow GDD section 16.

`NetworkRecipes` registers during FML post-initialization after GregTech. The pinned GT5 sources above define the Assembler in `RecipeMaps.assemblerRecipes`, with six LV and nine MV input slots in `LoaderMetaTileEntities`. `MaterialsInit` names the LV and MV circuit materials Basic and Good. The adapter follows GT's `AssemblerRecipes` with `GTOreDictUnificator`, `ItemList`, `TierEU.RECIPE_LV` and `TierEU.RECIPE_MV`. `GTUtility.getIntegratedCircuit` supplies selectors. A missing ingredient or rejected recipe aborts registration. No original recipe, registry ID or save schema changes. The controller output remains GT's machine stack with metadata 29300.

The [network kit](qa.md#network-kit) uses the inventory API of GT5 5.09.54.265. `MTEBasicMachine.onPostTick` can finish a batch and start the next on the same tick. The test checks the accumulated output against elapsed processing ticks and the actual EU debit. It moves intermediates via `BaseMetaTileEntity.decrStackSize`, which delegates to `CommonMetaTileEntity` to split a stack or clear the exhausted slot. The returned stack goes to the next machine's input. `MetaTileEntity.setInventorySlotContents` stores the selected circuit at count zero. GT serializes the real inventory in `CommonBaseMetaTileEntity` and the EU store in `BaseMetaTileEntity`. The test's balance record lives only in the disposable world.

The [LV Assembler window test](qa.md#lv-assembler-output-through-the-survival-client) uses the default ModularUI2 path in GT5 5.09.54.265. `LoaderMetaTileEntities` builds the Assembler with `MTEBasicMachineWithRecipeBuilder`. `MTEBasicMachineWithRecipe.useMui2()` selects `MTEBasicMachineBaseGui.createItemOutputSlots`. Its `MachineModularSlot` allows extraction only. The client resolves the output by handler and machine slot index and the destination by player and inventory index. It sends two ordinary `PlayerControllerMP.windowClick` actions on the rendered window. The integrated server checks the actual tile, cursor and inventory between actions. The fixture moves the player into range for the interaction and leaves GT's access checks intact.

The [two-window test](qa.md#collect-both-component-stacks-through-assembler-windows) uses the same GT5 path for both tiers. The LV and MV Assemblers have six and nine input slots respectively. Each visit resolves its own `MachineModularSlot` using the live inventory handler and `MTEBasicMachine.getOutputSlot()`. The server publishes a separate interaction for the MV window after the LV container closes. The test continues to check the first machine and its owner's first BQ completion while collecting the second stack. The fixture still supplies the platforms, movement, power, upstream materials and transfers to the five remaining jobs.

The [cable pickup](qa.md#collect-crafted-data-cables-in-the-hotbar) uses GT5's LV Assembler output and the ModularUI2 2.3.94 player slot for hotbar index 6. The client resolves the player slot with `ModularSlot.getPlayerSlotPlayer` and `getSlotIndex()`, then clicks its window-specific `slotNumber`. The integrated server verifies the spare transceiver, the two original completion times and all three machine outputs. The fixture moves the player and supplies upstream inputs. It extracts the remaining four equipment stacks through inventory APIs and skips the occupied cable slot.

The [LV equipment test](qa.md#collect-the-monitoring-cover-and-configuration-tool) checks the selectors in GT5 5.09.54.265 during every pickup. `MTEBasicMachine.getCircuitSlot()` returns 4 in the machine inventory. `GTUtility.getIntegratedCircuit(config)` uses `ItemList.Circuit_Integrated.getWithDamage(0, config)`. Compare the complete zero-count stack for configurations 11 and 12. The client resolves the player's hotbar indices 4 and 8 separately from the machine slots. The fixture validates all five destinations before filling the two empty MV slots. Movement, upstream supplies and transfer of components to the equipment jobs remain scripted.

The [seven-window test](qa.md#collect-all-seven-assembler-outputs-through-windows) also collects both MV equipment outputs. GT5 5.09.54.265 `MetaTileEntity.getStackForm(1)` uses the shared machine block with the MTE ID as damage. Check the MK I metadata as well as the item when looking for duplicates. The sixth pickup fills hotbar index 5. The client selects the empty terminal slot at index 7 before pressing Use again. The server verifies the selected index and empty hand on the actual interaction. The seven-window path bypasses both scripted output extraction and hotbar filling. The remaining scripted inputs and transfers are unchanged.

The [cable input test](qa.md#load-one-transceiver-through-the-cable-assembler-window) uses GT5 5.09.54.265 `MTEBasicMachineBaseGui.createItemInputSlots`. It builds a writable `MachineModularSlot` on `machine.inventoryHandler` at `getInputSlot() + i`. For this recipe, copper and rubber occupy the first two positions. The third input is machine index 7 (base 5 plus 2). Resolve it by handler and index, then use the rendered container's `slotNumber` for the click. ModularUI2 2.3.94 `ModularContainer.slotClick` in normal mode moves one item on a right click into a valid empty slot. The server checks the split and the closed window before precharge. The fixture skips that occupied input when routing components. Only the input and output visits for this job may reuse a machine, with different window IDs.

For the [three LV input visits](qa.md#load-transceivers-through-three-lv-assembler-windows) the client resolves each slot against that machine’s own inventory handler. The transceiver goes into GT index 6 for the cover (after the sensor) and index 7 for the tool (after the circuit and sensor). The server checks that earlier inputs stay in place while the owner loads the next machine. Only the matching output visit can reuse a tile. The fixture adds the zero-count integrated circuits at `getCircuitSlot()` (index 4) after precharge. Both selectors must survive collection and restart.

The [controller input test](qa.md#load-two-transceivers-through-the-controller-assembler-window) places two transceivers at `getInputSlot() + 2` after the hull and processor positions. In ModularUI2 2.3.94, `ModularContainer.slotClick` handles an occupied slot separately. A normal right click adds one item when the slot accepts the stack, the item, damage and tags match and there is room. The integrated server checks the machine, cursor and player slot after each click before permitting the next action. The fixture skips the full pair when it adds other inputs.

The [terminal input test](qa.md#load-the-terminal-pair-and-verify-all-five-assemblers) uses the terminal Assembler’s third input for the last pair. Both the GT input and the empty player hotbar slot used to open the window have inventory index 7. Resolve the machine slot by its own handler and use its window-specific slot number. The fixture checks all preloaded machines in a separate pass before it supplies the first job. A missing part in the last machine therefore stops the test before any other job receives ingredients.

The [processor input test](qa.md#load-all-three-processors-through-the-mv-windows) moves the processors in the same two MV windows as the transceivers. In GT5 5.09.54.265 both recipes place processors at `MTEBasicMachine.getInputSlot() + 1` (machine index 6). Resolve the player’s processor stack separately at inventory index 10. ModularUI2 2.3.94 `ModularContainer.slotClick` clears the cursor when a right click exhausts the held stack. Only the controller visit needs a return click. The integrated server checks both ingredients and the player’s inventory before authorizing the next click. The fixture skips both loaded inputs during supply.

## GUI-001c

The [energy tooltip](qa.md#searching-across-two-pages) resolves the row via `PageSync.display()` on every ModularUI2 2.3.94 tooltip build. `RichTooltip.draw` invalidates auto-updating content and `buildTooltip` clears earlier lines before invoking the builder. Only ACTIVE and IDLE rows have readings. The decoder already rejects negative EU and stored EU above capacity. A zero capacity displays the no-storage message. For positive capacity the client divides decimal values before percent formatting and rounds down to two decimal places so only a full buffer reads 100%. No extra requests or world access.

## GUI-001d

Left-click a position to copy signed X Y Z with single spaces, suitable for the existing search field. The client checks the drawn face and position against the current authorized row. A pending request, timeout, empty row, STALE, UNLOADED, UNAVAILABLE or ERROR blocks copying. A verified host can still be located during a cable split, power loss or polling wait. No new packets or server state. The client uses the same clipboard write as Minecraft 1.7.10 and reports failure if the desktop refuses it. It never reads or clears the player's clipboard.

## GUI-001f

Right-click the position of a machine to follow all its sensors at that address. The same authorization, freshness and rendered position checks apply as for copying. The search field and its ModularUI2 value receive the full signed address. Clearing both filters keeps every cover at this address visible through state changes. The normal rate-limited query runs on the next eligible update. Use the matching server build for exact three-coordinate matching. The request format is unchanged.

## GUI-001n

When an exact address is already selected with all states and faces, right-click a position to follow just that cover. Right-click the remaining row to restore all covers at this address. The localized prompt tracks the next action. Only the current rendered address and face can be selected. Both transitions clear old results immediately and use the existing rate-limited server query. The reset button still returns to the whole network.

## GUI-001g / GUI-001h

Hover the state of a verified sensor. A confirmed break shows the removed cable's X Y Z in the terminal's dimension. The server uses the same transient evidence as NET-003e. An unloaded path or ambiguous cut retains generic help. The client only sees the position. It cannot turn it into quest evidence. For STALE, the first line reports age in server ticks when the page was built. The next line retains the troubleshooting advice. The client never extrapolates. For NO_POWER with a READY controller, the status advises waiting for the next poll. The first packet alone cannot authorize a reading. Pending navigation, query changes and timeouts hide both state and energy tooltips.

Use matching builds. Bit 6 of the **row state** marks optional details. Each tagged DISCONNECTED payload has three signed 32-bit coordinates and a reserved -1 word. Each tagged STALE payload has a signed 64-bit age above 100 and a reserved zero long. The decoder rejects other tagged states, heights outside 0–255, invalid ages and incorrect reserved fields. Both decoded EU fields stay at -1. Untagged rows, page size, requests, permissions and save data are unchanged. Older clients reject pages containing tagged rows.

## GUI-001m

Hover a disconnected status with a confirmed break and left-click the status to copy the cable's signed X Y Z. The position cell still copies the host. ModularUI2 2.3.94 rebuilds the dynamic tooltip on draw. The press handler checks that the current visible row still has the same host, cover face and break as the tooltip. A changed filter, pending navigation, timeout or recovery blocks the copy. A successful write or clipboard failure replaces the prompt for 1.8 seconds. The action is local and sends no request.

## GUI-001o and GUI-001p

Right-click the disconnected status after its tooltip shows a break. The same host, cover face and cable coordinates must still be visible and current. The terminal selects Cable break, fills the search box with that address and clears the face constraint. Left-click still copies the break. The state selector also offers Cable break immediately after Disconnected. With this filter, an empty field lists every confirmed break, a fragment searches cable positions and a full X Y Z matches just that cable.

The server checks up to 32 declarations in the authorized network before pagination. Only a verified DISCONNECTED row with current repair evidence can match. The coordinates never select a world lookup. Ordinary searches continue to match host addresses. Repaired or unconfirmed rows drop out on refresh. The existing send path records quest observations only for rows actually sent.

After following a machine, cover or break, right-click the reset button to return. The client requests the original query first. If the previous page still exists, it requests that page after the usual cooldown. The intermediate first page stays hidden. A reduced result set falls back to the last available page.

## GUI-001ad and GUI-001ae

Hover over No power to locate the MK I. An owner who disabled the MK I sees how to resume monitoring, regardless of the stored EU. An enabled controller below 16 EU shows the shortfall for one tick. Left-click the status to copy the controller's signed coordinates. Left-clicking the position still copies the machine. Right-clicking the status keeps the state filter. A packet that arrived before the first paid tick shows the waiting hint.

When a filter hides every row, right-click the MK I header to search the network for sensors without power. This requires a stopped controller and a declared sensor. The existing unloaded list takes precedence. The global No power filter cannot open itself. Right-click `x` to return.

Both actions use the authorized page and recheck the window, sequence, MK I location, power state and EU before acting. Copy also requires the same host, cover face and sensor state. Navigation and timeouts suppress both actions. No additional server fields or world lookups are required. See the [two-page Survival check](qa.md#searching-across-two-pages).

## GUI-001ab and GUI-001ac

Hover over a live EU value in a terminal row. Right-click 0 EU to show empty buffers or a positive value to rank machines by charge. Both shortcuts use the [existing filters](#gui-001q-and-gui-001r) across the whole authorized network. Right-click `x` to restore the previous search, face and page.

The cell only offers a shortcut when capacity is positive and the target query differs from the current one. Immediately before navigation the client checks the window, slot, machine address, cover side, state, balance and capacity again. A changed or expired reading cancels the click. The original query protocol, server checks and sampling schedule are unchanged.

## GUI-001z and GUI-001aa

Hover over a status and right-click to find all sensors in that state on this MK I. This clears coordinate and face constraints. A confirmed cable break retains its own copy and search actions. While the controller awaits its first paid tick, the waiting hint takes precedence over a NO_POWER shortcut. A STALE report has a searchable state and no EU. A window that stops receiving updates loses its actions after five seconds.

The status shortcut rechecks the open container, slot, address, face, state and absence of a confirmed break. A new balance alone leaves it usable. The same selection cannot add another return point. All searches use existing selectors and server permission checks.

Right-click `x` once per step to retrace up to four searches in the current window. Keep only each query and page index. A fifth step drops the oldest entry. A manual edit or left-click reset clears the entire history. Each return waits for fresh data. See the [two-page check](qa.md#searching-across-two-pages).

## CONTENT-001c

The LV cover and tool show installation and diagnostic controls through the client item tooltip. On a failed bind the server rechecks the selected controller and installed cover before consulting the completed network graph. For a missing reciprocal path, the fallback hint gives the adjacent cable position on the effective GT face. See [NET-004o](#net-004o) for a verified alternative. Failed removals and ambiguous failures keep the generic message.

## CONTENT-001b

### Artwork provenance

Codex authored all ten [GTIE sprites](../src/main/resources/assets/gtie/textures/) for this project on 2026-12-14. Each was drawn from scratch as a 16×16 character grid with a custom steel, copper and cyan palette. A local Java ImageIO writer mapped each character to one RGBA pixel. The lossless PNGs are the editable assets. No external artwork, tracing, model files or third-party textures were imported. No separate license is assigned here.

| Path relative to `assets/gtie/textures/` | Use |
| --- | --- |
| `items/data_transceiver.png` | Opposing signal arrows and contacts |
| `items/control_processor.png` | Socketed chip with an exposed die |
| `items/configuration_tool.png` | Two-prong probe with a copper grip |
| `items/monitoring_cover.png` | Sensor lens in inventory |
| `blocks/data_cable.png` | Shielded data port on all six faces |
| `blocks/industrial_terminal.png`, `blocks/terminal_vent.png` | Screen on sides and vent on top and bottom |
| `blocks/gtie/monitoring_cover.png` | Installed sensor on the host face |
| `blocks/gtie/controller.png`, `blocks/gtie/controller_active.png` | Dim and lit front panels over the GT MV casing |

Forge handles the item and block atlases. Only client methods register and select the terminal vent. GT5-Unofficial 5.09.54.265 exposes `Textures.BlockIcons.custom(domain, path)`. Its `GTCustomBlockIconContainer.create` caches by path alone, so keep the extra `gtie/` prefix on the three GT icons. Register them at initialization before atlas stitching. The controller selects its panel from GT's existing active flag. The paintable casing still comes from `MACHINE_CASINGS` at runtime. The cable and terminal motifs are static and convey no live readings. No added ticks, packets, facing metadata or save changes.
