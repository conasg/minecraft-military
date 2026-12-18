// Unified monorepo for the four-mod Minecraft 26.3 / Fabric ecosystem:
//   1. :acoustics          — standalone long-range speed-of-sound, EFX absorption & terrain echo engine (acoustics.jar)
//   2. :overpressure       — standalone physics/blast/shockwave/volumetric plume/EMP/radiation engine (overpressure.jar)
//   3. :modern-engineering — civilian power, cabling, machines, concrete/doors, lighting & nuclear fuel (modern_engineering.jar)
//   4. :modern-warfare     — military radars, guided missiles, drones, air defence & modular warheads (modern_warfare.jar)
//
// Each mod keeps its pure-Java `:core` (zero Minecraft imports, fast JUnit 5 suite) alongside its
// `:fabric` integration module, and emits its own independent mod JAR so players can mix and match.
plugins {
    id("net.fabricmc.fabric-loom") version "1.19.7" apply false
}

subprojects {
    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(
            listOf(
                "-Xlint:all,-processing,-serial,-classfile,-deprecation,-this-escape",
                "-Werror",
            )
        )
    }
}
