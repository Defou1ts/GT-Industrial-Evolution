# Quality gates

- Use JDK 21 for `bash test.sh` (Java 8 bytecode). The Gradle JUnit suite also invokes both domain suites.
- Run `python3 tools/build_questbook.py` for the offline quest catalog. Verify actual BetterQuesting import and translations separately.
- Use Gradle 9.3.1 on JDK 25 with GTNHGradle 2.0.20. There is no wrapper. Allow toolchain provisioning and provide writable Gradle and Maven caches. In a read-only home, set `GRADLE_USER_HOME` and point the JVM's `user.home` at a writable scratch directory for the Eclipse formatter.
- Run `gradle --no-daemon spotlessCheck build` on a clean checkout. To correct violations locally use `gradle --no-daemon spotlessApply`, inspect the diff and commit it. CI checks committed sources directly.
- Keep the development server isolated under `run/` with a new world, a loopback bind and a separate port. Never commit its settings, EULA, logs or saves. Back up existing worlds before any migration test.

Release gates include actual client and dedicated startup, ownership and multiplayer checks, GT covers, power and cable behavior, GUI permissions, unload/restart and migration, survival recipes, NEI, BQ, GTNL coexistence and profiling. Record untested cases explicitly.
