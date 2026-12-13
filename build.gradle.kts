import java.time.Duration
import java.util.Properties

plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

// Keep the dependency-free test.sh entrypoints and execute the same assertions in Gradle.
dependencies {
    testImplementation("junit:junit:4.13.2")
}

tasks.named<Test>("test") {
    useJUnit()
}

// Explicit opt-in only. The test mod is never part of the production JAR or a normal runServer.
if (providers.gradleProperty("gtieSmoke").isPresent) {
    val mode = providers.gradleProperty("gtieSmoke").get()
    require(mode in listOf("", "save", "restore")) { "Use -PgtieSmoke, -PgtieSmoke=save or -PgtieSmoke=restore" }
    val smokeDir = file("run/gtie-smoke")
    val passed = smokeDir.resolve("controller.passed")
    tasks.named<JavaExec>("runServer") {
        classpath(sourceSets.test.get().output)
        workingDir(smokeDir)
        systemProperty("gtie.smoke", mode)
        timeout.set(Duration.ofMinutes(10))
        doFirst {
            val settings = Properties()
            smokeDir.resolve("server.properties").inputStream().use { settings.load(it) }
            check(settings.getProperty("server-ip") == "127.0.0.1" &&
                settings.getProperty("level-name") == "gtie-smoke") {
                "The GTIE smoke test requires a loopback-only disposable gtie-smoke world"
            }
            check(!passed.exists() || passed.delete()) { "Cannot reset the GTIE smoke result" }
        }
        doLast {
            check(passed.isFile) { "The GTIE controller smoke test did not complete. Inspect the server log." }
        }
    }
}
