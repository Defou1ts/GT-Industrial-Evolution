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
