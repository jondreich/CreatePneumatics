# Create Pneumatics

A Create addon mod for Minecraft 1.21.1 on NeoForge.

| | |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268 |
| Create | 6.0.10 (`6.0.10-281` on maven) |
| Mod id | `create_pneumatics` |
| Package | `com.robstolarz.createpneumatics` |

## Development

Requires Java 21 (Gradle will provision it via the foojay toolchain resolver if needed).

```bash
./gradlew build          # compile and package the mod
./gradlew runClient      # launch a dev client with Create loaded
./gradlew runServer      # launch a dev server
./gradlew runData        # run data generation
```

The built jar is written to `build/libs/`.

## Project layout

- `src/main/java` — mod sources
- `src/main/resources` — assets/data (and `src/generated/resources` for datagen output)
- `src/main/templates/META-INF/neoforge.mods.toml` — mod metadata template; versions come from `gradle.properties`
- `build.gradle` — ModDevGradle config, Create + its bundled libraries are declared here

To update Create, change `create_version` in `gradle.properties` (and the matching Ponder/Flywheel/Registrate versions if they changed).
