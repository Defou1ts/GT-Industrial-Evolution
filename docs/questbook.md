# The Industrial Journey
12 chapters, 62 draft quests, 186 localized entries (English, Russian, German). Full original catalog migrated to questbook/parts. Stable UUIDv5 keys preserve identity across localization and source split. Read questbook/README.md for regeneration and validation.

## QUEST-001a

The [GTNH 2.9.0 manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/master/releases/manifests/2.9.0.json) pins [BetterQuesting 3.8.92-GTNH](https://github.com/GTNewHorizons/BetterQuesting/tree/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java). The fork includes Standard Expansion. `TaskRetrieval` reads each required stack through `JsonHelper.JsonToItemStack` and `BigItemStack`. Use the full Forge registry name, integer Count and short Damage. The icon always shows one item. Objective counts come from the original quests. For example, the controller needs two processors, so the processor quest requires two one-item Assembler batches.

| Quest key | Registry name | Damage | Required |
| --- | --- | ---: | ---: |
| network.transceiver | gtie:data_transceiver | 0 | 2 |
| network.cable | gtie:data_cable | 0 | 8 |
| network.cover | gtie:monitoring_cover | 0 | 1 |
| network.tool | gtie:configuration_tool | 0 | 1 |
| network.processor | gtie:control_processor | 0 | 2 |
| network.controller | gregtech:gt.blockmachines | 29300 | 1 |
| network.terminal | gtie:industrial_terminal | 0 | 1 |

Each fragment uses signed 64-bit UUID halves for quests and prerequisites. `UuidConverter.encodeUuid` retains Base64 URL padding in filenames. `QuestTranslation` uses unpadded `betterquesting.quest.<uuid>.name` and `.desc` keys and falls back to the literal English property. Preserve the full catalog's `gtie.quest.*` keys separately.

The [dedicated check](qa.md#betterquesting-tasks) loads twelve fragments into a separate in-memory database. The seven retrievals check possession without consuming items. They cannot establish crafting provenance.

### Collecting dropped parts

Once you hold both Data Transceivers in Survival, you can put one straight into the cable recipe and the other into the cover recipe. Picking them up one at a time works. Each unlocked item task above checks the total you hold when you pick up a matching part.

Standard Expansion [queues inventory changes for the next server tick](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/bq_standard/handlers/EventHandler.java). GTIE also checks the matching personal task on FML's `ItemPickupEvent`, after insertion. Only stacks in the main inventory and hotbar count. A remainder on the ground cannot supply missing items. BetterQuesting records completion on its usual cycle. [Verify the transfer and restart](qa.md#spending-parts-on-the-pickup-tick).

### Returning with parts

If you return to Survival with two Data Transceivers in your inventory or hotbar, you can use them for cable and cover immediately, even on your first login after the MV chapter was added. The task registers on entry. The book completes the quest on its normal cycle. Keep any parts for locked quests until their prerequisites complete.

Forge fires `PlayerLoggedInEvent` after inventory restoration. GTIE runs after [BetterQuesting's join handler](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/handlers/EventHandler.java). The server checks the current player's seven personal retrievals once against the live database because the saved active list can predate the chapter. The same ownership, stack and prerequisite checks apply as for the Assembler. Fake players, creative mode, edit mode and shared parties are excluded. [First-pair verification](qa.md#spending-the-first-pair-after-adding-the-mv-chapter) covers both the item cost and the book.

### Picking up parts with the Assembler open

Move the output into the main inventory or hotbar before using it in another recipe. Two Data Transceivers can occupy separate slots. The owner can keep the machine open while the task registers. The quest itself follows BetterQuesting's normal completion cycle.

The [Standard Expansion listener](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/bq_standard/handlers/PlayerContainerListener.java) watches `inventoryContainer`. Minecraft 1.7.10 updates `openContainer` while a machine is open. At the end of a server player tick, `AssemblerRetrievals` checks the live owner's loaded GT Assembler and usable ModularUI2 window within eight blocks. It counts exact item and damage pairs in one pass over the main inventory. The cursor and machine slots never contribute.

Only the seven personal retrievals above can trigger the book's own `IQuest.detect`. The task must match its ID, prerequisites, stack and count, be unlocked and have no consumption, sharing, repetition or rewards. Other quests and multi-member parties keep their normal handling. This adds no packets, completion flags, payouts or saved data. [Test the open window](qa.md#collect-all-seven-assembler-outputs-through-windows) separately from reconnect and server synchronization.

### Collecting the kit from a chest

If you store the outputs in a chest, move the parts to your inventory or hotbar. You can keep the chest open while the seven personal item quests register in order. Items left in the chest or on the cursor do not count. You keep the parts for the next recipe or for placement.

During a vanilla chest session the server checks the same seven goals against the player's own stacks. It never scans storage or moves items. The [chest test](qa.md#collecting-the-kit-from-a-chest) covers both the intermediates and the finished kit.

### Collecting parts together

You can collect the transceivers and processors in one trip. Keep them in your inventory or hotbar until their tasks register. When the transceiver quest completes, the book checks for two processors even if you have left the Assembler. The same applies to the MK I once both the tool and processor quests complete, then to the terminal after the MK I. Parts spent or placed before their task unlocks do not count.

BetterQuesting 3.8.92-GTNH [posts a completion event](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/handlers/EventHandler.java) before refreshing its active quests. An earlier inventory change may have reached only the parent. On that event the server checks only direct dependents of completed GTIE prerequisites, using the same personal retrieval checks as the open Assembler. BQ verifies the live inventory and handles completion on its regular cycle. No item history or extra polling is needed.

### MK I power event

`network.power` retains UUID `fa12b7d3-71df-53de-9561-979929cf128b` and requires `network.controller`. Its only task is `gtie:controller_powered` in slot 0. The generator rejects changes to the target, count or prerequisite. The task title uses the GTIE language files. Keep the event tied to the actual server debit even when the MK I is already active.

With BetterQuesting and Standard Expansion loaded, GTIE registers five optional tasks through `ApiReference.TASK_REG` during post-init. The pinned registry requires `IFactoryData` despite its deprecation. The listener looks up the quest by UUID in `ApiReference.QUEST_DB` after a successful 16 EU tick. It checks the prerequisite for the current owner, rejects shared or repeatable power quests, and rechecks the live controller before marking that owner's task complete. Repeated ticks skip completed tasks. Manual Detect does nothing. A listener exception disables only that milestone until restart.

BQ's `TaskBase` persists completion UUIDs and marks changes dirty. BQ handles the subsequent quest update. GTIE stores no extra progress in the tile or world registry. There are no rewards in these fragments. Test live progression, teams, restart and rewards separately under QUEST-001b.

### First sensor connection

`network.connect` keeps UUID `4620ae9a-8822-5beb-a49c-2b3101de322c`. It requires `network.power`, `network.cover` and `network.cable` for the same owner. Its icon is the Monitoring Cover. Its single task, `gtie:sensors_connected`, accepts one fresh IDLE or ACTIVE reading via a data cable on the sensor face. Direct neighbors of the MK I can supply telemetry but do not demonstrate the cable step in this quest. An offline declaration, a stale reading, a manual check or a failed poll gives no credit.

The paid controller submits the ordinary bounded poll. GTIE validates the live controller, host, cover UUID, face and ownership. A successful batch signals the listener once after accepting readings, provided the graph stayed valid and powered. This adds no second machine poll or chunk load. BQ checks the task identity, exact prerequisites and owner just as for power.

### Terminal telemetry

`network.telemetry` keeps UUID `7136a535-ef0b-5b0f-a462-ef16eca712c1` and requires `network.connect` and `network.terminal`. It uses the terminal icon and a single `gtie:telemetry_seen` task. Keep the same sensor visible in the same owner window during a recipe and until the machine goes idle. A powered controller and an open terminal alone give no credit.

The server counts a page after handing it to ModularUI. An ACTIVE row must include valid EU values and positive recipe progress below the maximum. A later IDLE sample must show both progress counters at zero within 100 ticks of the last running sample. GT can stay ACTIVE for the tick that clears the counters. Changing the page or filter to hide the row, losing access, or displaying an invalid reading interrupts the observation. No progress flags or sensor identities travel over the wire. This measures what the server sent. It cannot certify rendering, a player's attention or the output of an arbitrary third-party machine.

### Cable diagnosis

`network.diagnose` keeps UUID `40ba83c8-a233-5fa4-b283-c937c19e6af4`, requires `network.telemetry` and uses the Data Cable icon. Its only task is `gtie:disconnect_recovered`. Disconnect a live cable from the powered network. Leave the machine loaded and find its DISCONNECTED row in the terminal. Close the window, restore the cable and bind it if necessary. The next successful poll of that sensor over a restored cable route completes the task for the owner.

The server distinguishes removal or explicit unbinding from an unavailable cable chunk. A filtered row, another machine's reading, a replacement sensor or a manual check cannot establish the repair. The observation is temporary. Power loss, controller or cable unload, or unloading the observed sensor cancels it. If interrupted, repeat the break and observation. BQ checks the completed prerequisite at recovery. The GTIE network saves no diagnostic progress.

### Eight machines

`network.expand` keeps UUID `34a33d8a-67ae-53be-9458-d6b039b84fa6` and requires `network.diagnose`. It uses the Monitoring Cover icon. The catalog target `sensors_connected:8` maps to `gtie:eight_machines_connected`. The first connection still uses `gtie:sensors_connected`.

Keep eight distinct machines reporting to one powered MK I at the same time. Two covers on the same block use two sensor slots but count as one machine. After a successful cable poll the server checks current ACTIVE or IDLE readings and verifies the loaded hosts, owners and cover identities. Direct neighbors also count. A disconnected, stale or unavailable reading cannot contribute. After a split, restore connectivity and wait for fresh readings. No cumulative count is saved.

The other 50 drafts stay out of BQ until their events have authoritative evidence. The mod does not install quests automatically. Never use `QuestCommandDefaults.load` to merge fragments into an existing pack. It clears the current quest database.

## QUEST-001c

**Eyes of Industry** is optional. Use this once for an isolated GTNH 2.9.0 test world with BetterQuesting 3.8.92-GTNH, format 3.1.0. Let BQ create the pack database on first startup. Stop the server cleanly and make a complete backup. Keep that backup offline. The example uses Python 3.11+ from the GTIE checkout, the initialized test instance and an unused output directory.

```sh
python3 tools/prepare_quest_world.py --server test-instance backups/world candidate
```

The [pack update check](qa.md#keeping-the-mv-chapter-after-startup) reads the instance's mods and config. It stops on a pending update marker, mismatched version or automatic default reload. Complete any actual pack update on a separate test instance first. Never bypass the check by changing version numbers. The tool leaves the instance alone.

The input folder must contain `level.dat` and `betterquesting/QuestDatabase.json`. Allow space for another entire world. The command compares files by SHA-256, appends the twelve validated definitions and one last line in a temporary copy, reads the database back and rechecks the backup before publishing `candidate/world`. Only the copied database changes. Existing line order, settings, player records, inventory and GTIE network data are preserved. No rewards or completion flags are added.

Use the same tested GTIE build on the isolated server and client. Start the prepared copy. Look for **Eyes of Industry** at the end of the quest book and hold two Data Transceivers for the first objective. The normal mod resources include all 26 UUID translations in each language. The five event tasks still need evidence from the network. The seven item tasks check possession.

An existing line, colliding quest, prior reference or orphan GTIE progress blocks preparation. Keep an already installed chapter on ordinary restarts. For conflicts or any failed validation, retain the stopped backup and investigate on fresh copies. Never reset BQ defaults to add this line. Treat a later replacement of pack quests as a separate migration. Verify a clean shutdown and restart, existing owner progress and remote synchronization before using an updated world.

## QUEST-001b

The network line uses the original **Eyes of Industry** title and LV–MV tier from `chapters.tsv`. Its UUID `03f2026b-4a3c-581d-a487-af400cb897db` comes from UUIDv5 with the existing namespace and the key `chapter/network`. The twelve entries in `generated/bq-lines/` reference the existing quest UUIDs. Their positions follow prerequisites from left to right. The line uses the MK I icon and 24-pixel entries. Its name and tier use the `betterquesting.questline.<uuid>.name` and `.desc` keys in each staged language file.

The [three-launch test](qa.md#live-betterquesting-restart) uses the live registries of a new disposable server world. In [BQ 3.8.92-GTNH](https://github.com/GTNewHorizons/BetterQuesting/tree/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting), `QuestLineDatabase` reads the signed `questLineIDHigh` and `questLineIDLow` halves and order. `QuestLine` reads the entries by quest ID. The fresh-world fixture requires empty quest and line databases, decodes the staged definitions separately, appends the chapter and calls `SaveLoadHandler.markDirty()` for the new definitions. BQ handles player progress and shutdown saves. Subsequent launches read only the saved world. All modes leave pack defaults untouched.

After restart, the solo owner earns `network.connect` and `network.terminal` before observing the [macerator recipe](#terminal-telemetry). The registered listener marks the task for that owner. BQ's [QuestInstance.update](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/questing/QuestInstance.java) records the completion timestamp after the task succeeds. The third launch checks that both records survived.

The [live repair test](qa.md#live-cable-diagnosis) starts from a separate copy of the same seven-completion save. After telemetry it tests a hidden split, a visible cable break and recovery through a newly bound cable. BQ persists eleven completions for the owner. The telemetry-only control retains ten. The [expansion scenario](qa.md#live-eight-machine-expansion) uses a third copy to test the registered listener after repair. Eight reporting covers on seven hosts earned nothing. Nine covers on eight hosts yielded a twelfth owner completion that persisted across restart. The detached test separately exercises locked prerequisites, ownership changes, power loss and splits.

The [client check](qa.md#client-check-of-the-three-solo-saves) uses the same stopped saves. [QuestDatabase.readProgressFromNBT](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/questing/QuestDatabase.java) applies only the supplied rows even when merge is false. The fixture requires one row per expected UUID before reading each snapshot so a missing row cannot inherit an earlier completion. It uses detached registries at the main menu. Historical pack saves, real player sessions, party changes, provenance and one-time rewards still need verification. Staged quests contain no rewards.

### Integrated Survival owner

The [live client fixture](qa.md#live-survival-quest-line) opens `GuiQuestLines` and checks the `CanvasQuestLine` buttons after Forge's post-draw event. It appends the staged chapter only to the empty test world. [BQ 3.8.92-GTNH](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/handlers/EventHandler.java) skips bulk synchronization for the integrated owner. Both sides share the live registries. The server requests scans via `bq_standard.handlers.EventHandler.schedulePlayerInventoryCheck`. BQ performs its own passive completion checks every 60 player ticks. The fixture never sets completion flags or changes pack defaults. Supplied items establish possession only. Dedicated login, network synchronization and crafting provenance remain open.

The [Survival Assembler kit](qa.md#survival-assembler-kit) checks the origin of the seven stacks within a controlled run. It waits for the two component retrievals before transferring the intermediates to the other five machines. BQ must retain those timestamps through consumption, placement and restart. Standard Expansion's `TaskRetrieval` checks possession. A matching stack from another source can also qualify in normal play. The test adds no provenance rule or payout to the pack.

The [cold restart](qa.md#cold-restart-of-a-survival-quest-world) uses `Minecraft.launchIntegratedServer` with the existing folder and null world settings. BetterQuesting loads its saved definitions and progress. With prior completions there may be no selected line, so the client calls `GuiQuestLines.navigateToQuest` for the unlocked diagnosis quest before checking the rendered buttons. For reward-free quests BQ 3.8.92-GTNH returns true from `hasClaimed` even without a claim. Read `IQuest.getCompletionInfo` for the persisted claim bit and timestamp. Check both across the 200-tick cache refresh and the following passive completion pass.

The [Survival repair client](qa.md#survival-cable-diagnosis) checks the task on both sides of the paid poll. The server removes one cable after the owner has completed telemetry. Two unfiltered terminal responses show the split before the player replaces and binds the cable using normal controls. BQ must keep the original ten completion timestamps and add only `network.diagnose`. The stopped registry must retain the new cable UUID. The separate dedicated fixture also exercises a hidden split.

The [kit repair client](qa.md#repair-with-an-assembled-kit) uses a spare cable and tool from the Assembler outputs. It checks all seven retrieval timestamps against the ten completions before the fault, then all ten against the eleven after diagnosis. The same eleven must survive a cold restart with the replacement cable in place.

The [Survival expansion client](qa.md#survival-network-expansion) waits for diagnosis and two updates in the repaired terminal. Eight sensor rows on seven distinct hosts must leave expansion pending. The integrated server then connects a ninth cover on an eighth machine. Only fresh samples from all eight positions qualify. The cold restart profiles check exactly ten, eleven or twelve completions, including their original timestamps, on copies of the corresponding stopped worlds.

The [kit expansion client](qa.md#expand-a-repaired-assembler-kit) runs the same eight-machine check after crafting and repairing the original network. All eleven earlier timestamps must stay unchanged while the final machine is pending. The supplied extension must leave the player's remaining equipment and the seven Assemblers untouched. The offline `--expand` comparison covers the BQ data for either expansion profile. The game test also verifies the block identities and the crafted inventory.

### Populated test copy

The [populated-world test](qa.md#populated-betterquesting-world) preserves the source and appends the network chapter to a copy. In [QuestLineDatabase.readFromNBT](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/questing/QuestLineDatabase.java), even a merge clears the order list and rebuilds it from the incoming lines. Reading only the new line into the live database can reorder the old ones. [QuestDatabase.readFromNBT](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/questing/QuestDatabase.java) also reuses an existing quest with a matching ID.

The test helper `QuestChapter` decodes both sets of definitions into detached registries. Before inserting anything it checks membership, prerequisites, matching IDs and orphan references. It adds the line after the existing entries with `setOrderIndex`. A repeat with matching definitions keeps the objects and their progress. A different definition under an existing UUID is rejected. The helper is absent from the mod JAR.

### Party progress

[The party test](qa.md#betterquesting-party-ownership) uses BetterQuesting 3.8.92-GTNH with a machine owner and a different party leader. [ParticipantInfo](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/api2/utils/ParticipantInfo.java) treats Forge fake players as solo participants. With two active server profiles, [TaskRetrieval](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/bq_standard/tasks/TaskRetrieval.java) can inspect both inventories and share task completion. A GTIE event checks the actual controller owner even when both players have the required quests.

BQ stores quest completion separately from task progress. [EventHandler.onPlayerJoin](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/handlers/EventHandler.java) calls [PartyManager.SyncPartyQuests](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/questing/party/PartyManager.java) with `markClaimed=false`. This can copy the power quest and its timestamp to the leader and unlock the next quest. The personal power task remains uncredited for the leader. Never infer machine permissions or a personal EU debit from quest completion. [PartyInvitations.acceptInvite](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/questing/party/PartyInvitations.java) follows a separate reset and sync path with `markClaimed=true`. The [invitation test](qa.md#betterquesting-invitations) exercises that path separately.

### Invitation claims

[QuestInstance.resetUser](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/questing/QuestInstance.java) removes task progress, completion and claim data for the joining UUID. When the party already has a completed quest, BQ copies the completion timestamp and marks the guest's copy claimed. This happens even on GTIE quests with no reward. [NetQuestAction](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/network/handlers/NetQuestAction.java) checks `canClaim` before dispatching a reward. Never infer item delivery from the copied flag.

**Open reward risk on BQ 3.8.92-GTNH.** If the joining player alone had claimed a reward, the party has no completion to copy back. A separate disposable test with `syncQuestRewards=false` observed that the player kept the item, lost the claim record and could qualify again after leaving and repeating the task. The check stopped at `canClaim=true`. No second item was requested.

The generator checks all fragments before writing them. The test importer checks the raw reward list before loading either registry. All twelve network fragments must remain reward-free until one-time delivery survives a party reset. The single paper reward belongs to an unrelated synthetic test quest outside the network line. No pack defaults or BQ settings are changed.

### Player receipt experiment

Only the [receipt smoke modes](qa.md#betterquesting-player-receipts) register `gtiesmoke:paper`. On BQ 3.8.92-GTNH, [QuestInstance.canClaimBasically](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/questing/QuestInstance.java) can return true again after a party reset. Both claim actions check each reward. The test reward checks the live quest, personal retrieval, player identity, inventory space and receipt again in [claimReward0](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/bq_standard/rewards/RewardItem.java) before delegating to BQ.

The server reserves one synthetic quest per player in `ForgeData.PlayerPersisted.gtiesmoke:paper`. The compound contains version 1, the player UUID and the quest UUID. Any existing entry or malformed parent blocks delivery. Minecraft saves the receipt and inventory in the same player file. Forge copies `PlayerPersisted` when cloning the player after death. BQ may continue to show an unclaimed completion because it has its own state.

The test also keeps a separate record in `data/gtiesmoke-paper-<player UUID>.journal` in the disposable world. It creates the file exclusively and forces version 1, the quest UUID, player UUID and PENDING to disk before calling the grant. It appends and forces ISSUED only after the inventory gained exactly one paper. A pre-existing file always blocks replay, including a truncated, mismatched or unsupported record. [QuestInstance.claimReward](https://github.com/GTNewHorizons/BetterQuesting/blob/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java/betterquesting/questing/QuestInstance.java) normally marks claims after the callback returns. The interruption tests throw within the callback and check both the BQ flag and the actual inventory.

PENDING can mean zero or one item. ISSUED confirms the insertion observed on the server thread, with no guarantee that a later player save retained it. The fixture denies automatic retries in both states. It cannot recover a lost item or protect against simultaneous rollback of the player and journal. Synchronous file operations are confined to this experiment. Gameplay rewards remain disabled pending safe recovery, performance and multiplayer checks.
