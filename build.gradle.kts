// Unified monorepo for the four-mod Minecraft 26.3 / Fabric ecosystem:
//   1. :acoustics          — standalone long-range speed-of-sound, EFX absorption & terrain echo engine (acoustics.jar)
//   2. :overpressure       — standalone physics/blast/shockwave/volumetric plume/EMP/radiation engine (overpressure.jar)
//   3. :modern-engineering — civilian power, cabling, machines, concrete/doors, lighting & nuclear fuel (modern_engineering.jar)
//   4. :modern-warfare     — military radars, guided missiles, drones, air defence & modular warheads (modern_warfare.jar)
//
// Each mod keeps its pure-Java `:core` (zero Minecraft imports, fast JUnit 5 suite) alongside its
// `:fabric` integration module, and emits its own independent mod JAR so players can mix and match.
import com.github.spotbugs.snom.Confidence
import com.github.spotbugs.snom.Effort
import com.github.spotbugs.snom.SpotBugsExtension
import com.github.spotbugs.snom.SpotBugsTask
import net.ltgt.gradle.errorprone.errorprone

plugins {
    id("net.fabricmc.fabric-loom") version "1.19.7" apply false
    id("net.ltgt.errorprone") version "5.2.0" apply false
    id("com.github.spotbugs") version "6.5.15" apply false
}

subprojects {
    pluginManager.withPlugin("java") {
        apply(plugin = "net.ltgt.errorprone")
        apply(plugin = "com.github.spotbugs")

        dependencies {
            add("errorprone", "com.google.errorprone:error_prone_core:2.50.0")
        }

        tasks.withType<JavaCompile>().configureEach {
            options.encoding = "UTF-8"
            options.compilerArgs.addAll(
                listOf(
                    "-Xlint:all,-processing,-serial,-classfile,-deprecation,-this-escape",
                    "-Werror",
                )
            )
            options.errorprone {
                // Sponge Mixin classes use synthetic @Shadow/@Inject members that Error Prone cannot see at compile time.
                excludedPaths.set(".*/mixin/.*")
                disableWarningsInGeneratedCode.set(true)
                // Keep all bug-catching checks active; disable Google-style/Guava/Minecraft-singleton noise.
                disable(
                    "MissingSummary",
                    "StringSplitter",
                    "EnumOrdinal",
                    "ImmutableEnumChecker",
                    "UnnecessaryParentheses",
                    "ArrayRecordComponent",
                    "ReferenceEquality",
                )
            }
        }

        extensions.configure<SpotBugsExtension> {
            toolVersion.set("4.9.8")
            effort.set(Effort.DEFAULT)
            reportLevel.set(Confidence.MEDIUM)
            excludeFilter.set(rootProject.file("config/spotbugs/exclude.xml"))
        }

        tasks.withType<SpotBugsTask>().configureEach {
            // Focus bytecode static analysis on production main/client sources (Error Prone -Werror still covers tests).
            if (name == "spotbugsTest") {
                enabled = false
            }
            reports.create("html") {
                required.set(true)
            }
            reports.create("xml") {
                required.set(true)
            }
        }
    }

    // JaCoCo coverage reports on all pure-Java :core simulation modules
    if (name == "core") {
        pluginManager.withPlugin("java") {
            apply(plugin = "jacoco")
            extensions.configure<JacocoPluginExtension> {
                toolVersion = "0.8.14"
            }
            tasks.named<JacocoReport>("jacocoTestReport") {
                dependsOn(tasks.named("test"))
                reports {
                    html.required.set(true)
                    xml.required.set(true)
                }
            }
        }
    }
}
