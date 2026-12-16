import com.gtnewhorizons.retrofuturagradle.mcp.GenSrgMappingsTask
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.time.Duration
import java.util.Properties

plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

// Compile the optional task and fixture against the pack version. Only quest smoke modes add BQ at runtime.
val questSmokeClasspath by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

// Keep the dependency-free test.sh entrypoints and execute the same assertions in Gradle.
dependencies {
    testImplementation("junit:junit:4.13.2")
    questSmokeClasspath("com.github.GTNewHorizons:BetterQuesting:3.8.92-GTNH:dev")
    compileOnly(files(questSmokeClasspath))
    testCompileOnly(files(questSmokeClasspath))
}

tasks.named<Test>("test") {
    useJUnit()
    // Legacy Minecraft initializes a relative logs/ directory even in the NBT tests.
    workingDir(layout.buildDirectory)
}

// CoFHCore and CodeChickenLib look in ../conf relative to the game directory.
// Use exactly the same names as RFG's compiled Minecraft classes, including unmapped SRG names.
val prepareLegacyMappings by tasks.registering {
    val mappings = tasks.named<GenSrgMappingsTask>("generateForgeSrgMappings")
    val tables = files(
        mappings.flatMap { it.inputSrg },
        mappings.flatMap { it.fieldsCsv },
        mappings.flatMap { it.methodsCsv }
    )
    val conf = layout.projectDirectory.dir("run/conf")
    inputs.files(tables)
    doLast {
        tables.forEach { table ->
            val target = conf.file(table.name).asFile
            if (target.exists()) {
                check(target.readBytes().contentEquals(table.readBytes())) {
                    "Different mappings in $target. Back up run/conf and let Gradle recreate it."
                }
            } else {
                table.copyTo(target)
            }
        }
    }
}

tasks.named("runClient") { dependsOn(prepareLegacyMappings) }
tasks.named<JavaExec>("runServer") {
    dependsOn(prepareLegacyMappings)
    doFirst {
        // RFG otherwise writes only online-mode and the first dev boot listens on every interface.
        val properties = workingDir.resolve("server.properties").toPath()
        if (Files.notExists(properties)) {
            Files.createDirectories(properties.parent)
            Files.write(
                properties,
                listOf("server-ip=127.0.0.1", "server-port=25578", "online-mode=true"),
                StandardOpenOption.CREATE_NEW
            )
        }
    }
}

val stageQuests by tasks.registering(Exec::class) {
    commandLine("python3", "tools/build_questbook.py")
}

// Only opt-in quest clients load translations under the test mod's resource root.
val questRestart = providers.gradleProperty("gtieQuestRestart")
val survivalMode = providers.gradleProperty("gtieSurvivalClient")
val kitModes = listOf(
    "kit", "kit-repair", "kit-expand", "kit-window", "kit-parts-ui", "kit-cable-ui", "kit-lv-ui", "kit-all-ui",
    "kit-cable-input", "kit-lv-input", "kit-controller-input", "kit-terminal-input", "kit-processor-input"
)
val questModes = listOf("quests", "repair", "expand") + kitModes
val survivalQuests = survivalMode.orNull in questModes
val restartProfile = providers.gradleProperty("gtieQuestProfile")
require(!restartProfile.isPresent || (questRestart.isPresent && restartProfile.get() in questModes)) {
    "Use -PgtieQuestProfile with one of $questModes only with -PgtieQuestRestart"
}
if (questRestart.isPresent || survivalQuests || providers.gradleProperty("gtieQuestClient").isPresent) {
    val fixture = layout.buildDirectory.dir("quest-client")
    val prepareQuestClient by tasks.registering(Sync::class) {
        dependsOn(tasks.testClasses)
        if (!questRestart.isPresent) dependsOn(stageQuests)
        from(sourceSets.test.get().output)
        from("generated/bq-lang") { into("assets/gtiesmoke/lang") }
        into(fixture)
    }
    tasks.named<JavaExec>("runClient") {
        dependsOn(prepareQuestClient)
        classpath(questSmokeClasspath, fixture)
    }
}

// Never open the supplied world in place. Only copy a completed Survival quest fixture to a fresh client.
if (questRestart.isPresent) {
    require(listOf("gtieQuestClient", "gtieSurvivalClient", "gtieSmoke").none { providers.gradleProperty(it).isPresent }) {
        "Run the quest restart separately from other smoke modes"
    }
    val profile = restartProfile.getOrElse("quests")
    val source = file(questRestart.get()).toPath()
    val target = file("run/gtie-quest-restart").toPath()
    val languages = file("generated/bq-lang").toPath()
    tasks.named<JavaExec>("runClient") {
        workingDir(target.toFile())
        systemProperty("gtie.questRestart", "true")
        systemProperty("gtie.questProfile", profile)
        systemProperty("java.awt.headless", "false")
        systemProperty("org.lwjgl.opengl.Display.allowSoftwareOpenGL", "true")
        timeout.set(Duration.ofMinutes(10))
        val passed = target.resolve("quest-restart.passed")
        doFirst {
            val world = source.resolve("saves/gtie-survival")
            check(questModes.all { mode ->
                val marker = source.resolve("survival-$mode.passed")
                if (mode == profile) Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)
                else Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)
            } && listOf("survival-client", "survival-recipe").all {
                Files.isRegularFile(source.resolve("$it.passed"), LinkOption.NOFOLLOW_LINKS)
            } && world.toRealPath() == world && listOf("level.dat", "data/gtie_networks.dat",
                "betterquesting/QuestDatabase.json").all {
                Files.isRegularFile(world.resolve(it), LinkOption.NOFOLLOW_LINKS)
            }) { "Supply a stopped, successful Survival quest client directory" }
            check(listOf("en_US", "ru_RU", "de_DE").all { Files.isRegularFile(languages.resolve("$it.lang")) }) {
                "Generate the quest translations before restarting"
            }
            check(!target.startsWith(source) && !source.startsWith(target) &&
                target.parent.toRealPath() == target.parent && !Files.isSymbolicLink(target)) {
                "Use separate, non-linked quest directories"
            }
            Files.createDirectories(target)
            check(Files.list(target).use { files -> files.allMatch {
                it.fileName.toString() == "options.txt" && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS)
            } }) { "Preserve the previous quest restart directory before running again" }
            if (profile in kitModes) {
                val balances = source.resolve("survival-$profile.passed")
                check(Files.size(balances) in 1L..256L) { "Missing or oversized Assembler balances" }
                Files.copy(balances, target.resolve("assembly.eu"), LinkOption.NOFOLLOW_LINKS)
            }
            val copy = Files.createDirectory(target.resolve("saves")).resolve("gtie-survival")
            Files.walk(world).use { paths ->
                paths.forEach { path ->
                    check(Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) ||
                        Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) { "Unexpected quest world link or file" }
                    Files.copy(path, copy.resolve(world.relativize(path)), LinkOption.NOFOLLOW_LINKS)
                }
            }
        }
        doLast {
            check(Files.isRegularFile(passed, LinkOption.NOFOLLOW_LINKS)) { "Quest restart did not complete" }
        }
    }
}

// The detached reader stays at the main menu.
if (providers.gradleProperty("gtieQuestClient").isPresent) {
    val snapshots = file(providers.gradleProperty("gtieQuestClient").get())
    tasks.named<JavaExec>("runClient") {
        workingDir(file("run/gtie-quest-client"))
        systemProperty("gtie.questSnapshots", snapshots.absolutePath)
        systemProperty("java.awt.headless", "false")
        systemProperty("org.lwjgl.opengl.Display.allowSoftwareOpenGL", "true")
        timeout.set(Duration.ofMinutes(8))
        val passed = workingDir.resolve("quest-client.passed")
        doFirst {
            check(!passed.exists() || passed.delete()) { "Cannot reset the quest client result" }
            for (name in listOf("saved", "restored", "control", "repaired", "repair-control", "expanded", "verified")) {
                check(snapshots.resolve("$name/betterquesting/QuestProgress").isDirectory) {
                    "Missing stopped quest snapshot $name"
                }
            }
        }
        doLast {
            check(passed.isFile) { "The GTIE quest client did not complete. Inspect the client log." }
        }
    }
}

// Drive the local player's normal use key in a fresh single-player world.
if (survivalMode.isPresent) {
    val mode = survivalMode.get()
    require(survivalQuests || mode in listOf("", "true", "recipe", "filter", "pages", "interrupt", "stale", "nei")) {
        "Use -PgtieSurvivalClient or set it to recipe, filter, pages, interrupt, stale, nei or one of $questModes"
    }
    val recipe = survivalQuests || mode in listOf("recipe", "filter", "interrupt", "stale")
    require(!providers.gradleProperty("gtieQuestClient").isPresent && !providers.gradleProperty("gtieSmoke").isPresent) {
        "Run the Survival client separately from other smoke modes"
    }
    tasks.named<JavaExec>("runClient") {
        if (survivalQuests) {
            systemProperty("gtie.questProfile", mode)
            systemProperty("gtie.survivalQuests", file("generated/bq-staging").absolutePath)
        } else {
            classpath(sourceSets.test.get().output)
        }
        workingDir(file("run/gtie-survival-client"))
        systemProperty("gtie.survivalClient", "true")
        systemProperty("gtie.survivalRecipe", recipe.toString())
        systemProperty("gtie.survivalFilter", (mode == "filter").toString())
        systemProperty("gtie.survivalNei", (mode == "nei").toString())
        systemProperty("gtie.survivalPages", (mode == "pages").toString())
        systemProperty("gtie.survivalInterrupt", (mode == "interrupt").toString())
        systemProperty("gtie.survivalStale", (mode == "stale").toString())
        systemProperty("java.awt.headless", "false")
        systemProperty("org.lwjgl.opengl.Display.allowSoftwareOpenGL", "true")
        timeout.set(Duration.ofMinutes(10))
        val directory = workingDir.toPath()
        val passed = directory.resolve("survival-client.passed")
        val recipePassed = directory.resolve("survival-recipe.passed")
        val filterPassed = directory.resolve("survival-filter.passed")
        val neiPassed = directory.resolve("survival-nei.passed")
        val pagesPassed = directory.resolve("survival-pages.passed")
        val interruptPassed = directory.resolve("survival-interrupt.passed")
        val questMarkers = questModes.associateWith { directory.resolve("survival-$it.passed") }
        val stalePassed = directory.resolve("survival-stale.passed")
        doFirst {
            check(!Files.isSymbolicLink(directory) &&
                Files.notExists(directory.resolve("saves"), LinkOption.NOFOLLOW_LINKS) &&
                Files.notExists(filterPassed, LinkOption.NOFOLLOW_LINKS) &&
                Files.notExists(neiPassed, LinkOption.NOFOLLOW_LINKS) &&
                Files.notExists(pagesPassed, LinkOption.NOFOLLOW_LINKS) &&
                Files.notExists(interruptPassed, LinkOption.NOFOLLOW_LINKS) &&
                questMarkers.values.all { Files.notExists(it, LinkOption.NOFOLLOW_LINKS) } &&
                Files.notExists(stalePassed, LinkOption.NOFOLLOW_LINKS) &&
                Files.notExists(recipePassed, LinkOption.NOFOLLOW_LINKS) &&
                Files.notExists(passed, LinkOption.NOFOLLOW_LINKS)) {
                "Preserve the previous Survival client directory before running again"
            }
        }
        doLast {
            val world = directory.resolve("saves/gtie-survival")
            check(Files.isRegularFile(passed, LinkOption.NOFOLLOW_LINKS) &&
                (!recipe || Files.isRegularFile(recipePassed, LinkOption.NOFOLLOW_LINKS)) &&
                (mode != "filter" || Files.isRegularFile(filterPassed, LinkOption.NOFOLLOW_LINKS)) &&
                (mode != "nei" || Files.isRegularFile(neiPassed, LinkOption.NOFOLLOW_LINKS)) &&
                (mode != "pages" || Files.isRegularFile(pagesPassed, LinkOption.NOFOLLOW_LINKS)) &&
                (mode != "interrupt" || Files.isRegularFile(interruptPassed, LinkOption.NOFOLLOW_LINKS)) &&
                (!survivalQuests || Files.isRegularFile(questMarkers.getValue(mode), LinkOption.NOFOLLOW_LINKS)) &&
                (mode != "stale" || Files.isRegularFile(stalePassed, LinkOption.NOFOLLOW_LINKS)) &&
                Files.isRegularFile(world.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS) &&
                Files.isRegularFile(world.resolve("data/gtie_networks.dat"), LinkOption.NOFOLLOW_LINKS)) {
                "The GTIE Survival client did not complete. Inspect the client log."
            }
        }
    }
}

// Explicit opt-in only. The test mod is never part of the production JAR or a normal runServer.
if (providers.gradleProperty("gtieSmoke").isPresent) {
    val mode = providers.gradleProperty("gtieSmoke").get()
    val modes = listOf("", "power", "kit", "kit-verify", "kit-deploy", "kit-restart", "save", "restore", "migrate",
        "quests", "quest-save", "quest-restore", "quest-verify",
        "quest-repair", "quest-repair-verify", "quest-expand", "quest-expand-verify",
        "quest-seed", "quest-merge", "quest-reload", "quest-party", "quest-party-restore",
        "quest-invite", "quest-invite-restore", "quest-receipt", "quest-receipt-restore", "quest-receipt-rollback")
    require(mode in modes) { "Use -PgtieSmoke or set it to ${modes.drop(1)}" }
    val populated = mode == "quest-merge" || mode == "quest-reload"
    val party = mode == "quest-party" || mode == "quest-party-restore"
    val invite = mode == "quest-invite" || mode == "quest-invite-restore"
    val rollback = mode == "quest-receipt-rollback"
    val receipt = mode == "quest-receipt" || mode == "quest-receipt-restore" || rollback
    val expand = mode == "quest-expand" || mode == "quest-expand-verify"
    val repair = expand || mode == "quest-repair" || mode == "quest-repair-verify"
    val verify = mode == "quest-verify" || mode == "quest-repair-verify" || mode == "quest-expand-verify"
    val observe = mode == "quest-restore" || mode == "quest-repair" || mode == "quest-expand"
    val questWorld = mode == "quest-save" || observe || verify || populated || party || invite || receipt
    val controllerMode = when (mode) {
        "quests" -> ""
        "quest-save", "quest-merge", "quest-party", "quest-invite", "quest-receipt" -> "save"
        "quest-repair-verify", "quest-expand-verify" -> "quest-verify"
        "quest-restore", "quest-repair", "quest-expand", "quest-reload", "quest-party-restore", "quest-invite-restore",
        "quest-receipt-restore", "quest-receipt-rollback" -> "restore"
        else -> mode
    }
    val stage = mode == "quests" || (questWorld && controllerMode == "save")
    if (stage) {
        tasks.named<JavaExec>("runServer") {
            dependsOn(stageQuests)
            systemProperty("gtie.questStaging", file("generated/bq-staging").absolutePath)
        }
    }
    val smokeDir = file("run/gtie-smoke")
    val world = smokeDir.resolve("gtie-smoke").toPath()
    val kitMarker = world.resolve("gtie-kit.passed")
    val deployedKit = world.resolve("gtie-kit-deployed.passed")
    val restartedKit = world.resolve("gtie-kit-restarted.passed")
    val seed = smokeDir.resolve("quest-seed").toPath()
    val telemetryMarker = world.resolve("gtie-quest-telemetry.passed")
    val repairMarker = world.resolve("gtie-quest-repair.passed")
    val expansionMarker = world.resolve("gtie-quest-expand.passed")
    val results = listOf(telemetryMarker, repairMarker, expansionMarker)
    val resultMarker = when {
        expand -> expansionMarker
        repair -> repairMarker
        else -> telemetryMarker
    }
    val questMarker = world.resolve(when {
        populated -> "gtie-quest-merge.passed"
        party -> "gtie-quest-party.passed"
        invite -> "gtie-quest-invite.passed"
        receipt -> "gtie-quest-receipt.passed"
        else -> "gtie-quest-save.passed"
    })
    val passed = smokeDir.resolve("controller.passed")
    tasks.named<JavaExec>("runServer") {
        classpath(sourceSets.test.get().output)
        workingDir(smokeDir)
        if (mode == "quests" || mode.startsWith("quest-")) classpath(questSmokeClasspath)
        if (questWorld) systemProperty("gtie.questWorld", "true")
        if (observe) systemProperty("gtie.questTelemetry", "true")
        if (repair) systemProperty("gtie.questRepair", "true")
        if (expand) systemProperty("gtie.questExpand", "true")
        if (populated) systemProperty("gtie.populated", "true")
        if (party) systemProperty("gtie.questParty", "true")
        if (invite) systemProperty("gtie.questInvite", "true")
        if (receipt) systemProperty("gtie.questReceipt", "true")
        if (rollback) systemProperty("gtie.questRollback", "true")
        systemProperty("gtie.smoke", controllerMode)
        timeout.set(Duration.ofMinutes(10))
        doFirst {
            val settings = Properties()
            smokeDir.resolve("server.properties").inputStream().use { settings.load(it) }
            check(settings.getProperty("server-ip") == "127.0.0.1" &&
                settings.getProperty("level-name") == "gtie-smoke") {
                "The GTIE smoke test requires a loopback-only disposable gtie-smoke world"
            }
            if (stage || mode == "quest-seed" || mode == "power" || mode == "kit") {
                check(Files.notExists(world, LinkOption.NOFOLLOW_LINKS)) {
                    "GTIE smoke mode $mode requires a fresh disposable world"
                }
            }
            if (mode == "kit-verify" || mode == "kit-deploy" || mode == "kit-restart") {
                val restart = mode == "kit-restart"
                val required = if (restart) deployedKit else kitMarker
                check(Files.isDirectory(world, LinkOption.NOFOLLOW_LINKS) &&
                    Files.isRegularFile(world.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS) &&
                    Files.notExists(restartedKit, LinkOption.NOFOLLOW_LINKS) &&
                    Files.notExists(if (restart) kitMarker else deployedKit, LinkOption.NOFOLLOW_LINKS) &&
                    Files.isRegularFile(required, LinkOption.NOFOLLOW_LINKS) && Files.size(required) in 1L..128L) {
                    if (restart) "Kit restart requires a deployed disposable kit world"
                    else "Kit verification requires a completed disposable kit world"
                }
                if (restart) {
                    val data = world.resolve("data")
                    check(Files.isDirectory(data, LinkOption.NOFOLLOW_LINKS) &&
                        Files.isRegularFile(data.resolve("gtie_networks.dat"), LinkOption.NOFOLLOW_LINKS)) {
                        "Kit restart requires the original network registry"
                    }
                }
            }
            if (mode == "quest-seed") {
                check(Files.notExists(seed, LinkOption.NOFOLLOW_LINKS)) { "Preserve the previous quest-seed first" }
            }
            if (mode == "quest-merge") {
                check(Files.isDirectory(seed, LinkOption.NOFOLLOW_LINKS) &&
                    Files.isRegularFile(seed.resolve("gtie-quest-seed.passed"), LinkOption.NOFOLLOW_LINKS)) {
                    "Quest merge requires a successful disposable quest-seed"
                }
                // Copy only the stopped fixture into a fresh world. Never follow links or replace a file.
                Files.walk(seed).use { paths ->
                    paths.forEach { source ->
                        check(Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS) ||
                            Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) { "Unexpected seed entry" }
                        Files.copy(source, world.resolve(seed.relativize(source)), LinkOption.NOFOLLOW_LINKS)
                    }
                }
            }
            if (questWorld && (controllerMode == "restore" || verify)) {
                check(Files.isDirectory(world, LinkOption.NOFOLLOW_LINKS) &&
                    Files.isRegularFile(questMarker, LinkOption.NOFOLLOW_LINKS) &&
                    Files.isRegularFile(world.resolve("betterquesting/QuestDatabase.json")) &&
                    Files.isDirectory(world.resolve("betterquesting/QuestProgress")) &&
                    (!(party || invite || receipt) || Files.isRegularFile(world.resolve("betterquesting/QuestingParties.json")))) {
                    "Quest restore requires a successful matching save in this disposable world"
                }
                if (verify) {
                    check(Files.isRegularFile(resultMarker, LinkOption.NOFOLLOW_LINKS) &&
                        results.all { it == resultMarker || Files.notExists(it, LinkOption.NOFOLLOW_LINKS) }) {
                        "Quest verification requires exactly one matching telemetry, repair or expansion result"
                    }
                } else if (observe) {
                    check(results.all { Files.notExists(it, LinkOption.NOFOLLOW_LINKS) }) {
                        "Use a fresh copy of the stopped quest-save before observing telemetry"
                    }
                }
                if (receipt) {
                    val guest = world.resolve("playerdata/00000000-0000-0004-0000-000000000004.dat")
                    check(Files.isRegularFile(guest, LinkOption.NOFOLLOW_LINKS) && Files.size(guest) > 0) {
                        "Receipt restore requires the saved guest profile"
                    }
                    val before = world.resolve("gtie-guest-before.dat")
                    check(Files.isRegularFile(before, LinkOption.NOFOLLOW_LINKS) && Files.size(before) > 0 &&
                        (Files.mismatch(guest, before) == -1L) == rollback) {
                        "Receipt mode must match the guest snapshot in a copy of the journal fixture"
                    }
                }
            }
            if (mode == "migrate") {
                check(Files.notExists(smokeDir.resolve("gtie-smoke/data/gtie_networks.dat").toPath())) {
                    "Migration smoke requires a disposable copy without a registry"
                }
            }
            check(!passed.exists() || passed.delete()) { "Cannot reset the GTIE smoke result" }
        }
        doLast {
            check(passed.isFile) { "The GTIE controller smoke test did not complete. Inspect the server log." }
            if (mode == "kit") Files.move(world.resolve("gtie-kit.eu"), kitMarker)
            if (mode == "kit-deploy") Files.move(kitMarker, deployedKit)
            if (mode == "kit-restart") Files.move(deployedKit, restartedKit)
            if (mode == "quest-seed") {
                Files.createFile(world.resolve("gtie-quest-seed.passed"))
                Files.move(world, seed)
            }
            if (questWorld && controllerMode == "save") Files.createFile(questMarker)
            if (observe) Files.createFile(resultMarker)
        }
    }
}
