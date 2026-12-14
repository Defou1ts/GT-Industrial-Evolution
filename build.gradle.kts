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

// Explicit opt-in only. The test mod is never part of the production JAR or a normal runServer.
if (providers.gradleProperty("gtieSmoke").isPresent) {
    val mode = providers.gradleProperty("gtieSmoke").get()
    val modes = listOf("", "save", "restore", "migrate", "quests", "quest-save", "quest-restore")
    require(mode in modes) { "Use -PgtieSmoke or set it to ${modes.drop(1)}" }
    val questWorld = mode == "quest-save" || mode == "quest-restore"
    val stage = mode == "quests" || mode == "quest-save"
    if (stage) {
        val stageQuests by tasks.registering(Exec::class) {
            commandLine("python3", "tools/build_questbook.py")
        }
        tasks.named<JavaExec>("runServer") {
            dependsOn(stageQuests)
            systemProperty("gtie.questStaging", file("generated/bq-staging").absolutePath)
        }
    }
    val smokeDir = file("run/gtie-smoke")
    val world = smokeDir.resolve("gtie-smoke").toPath()
    val questMarker = world.resolve("gtie-quest-save.passed")
    val passed = smokeDir.resolve("controller.passed")
    tasks.named<JavaExec>("runServer") {
        classpath(sourceSets.test.get().output)
        workingDir(smokeDir)
        if (stage || questWorld) classpath(questSmokeClasspath)
        if (questWorld) systemProperty("gtie.questWorld", "true")
        systemProperty("gtie.smoke", if (mode == "quests") "" else mode.removePrefix("quest-"))
        timeout.set(Duration.ofMinutes(10))
        doFirst {
            val settings = Properties()
            smokeDir.resolve("server.properties").inputStream().use { settings.load(it) }
            check(settings.getProperty("server-ip") == "127.0.0.1" &&
                settings.getProperty("level-name") == "gtie-smoke") {
                "The GTIE smoke test requires a loopback-only disposable gtie-smoke world"
            }
            if (stage) {
                check(Files.notExists(world, LinkOption.NOFOLLOW_LINKS)) {
                    "Quest smoke requires a fresh disposable world"
                }
            }
            if (mode == "quest-restore") {
                check(Files.isDirectory(world, LinkOption.NOFOLLOW_LINKS) &&
                    Files.isRegularFile(questMarker, LinkOption.NOFOLLOW_LINKS) &&
                    Files.isRegularFile(world.resolve("betterquesting/QuestDatabase.json")) &&
                    Files.isDirectory(world.resolve("betterquesting/QuestProgress"))) {
                    "Quest restore requires a successful quest-save in this disposable world"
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
            if (mode == "quest-save") Files.createFile(questMarker)
        }
    }
}
