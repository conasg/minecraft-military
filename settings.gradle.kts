pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/") {
            name = "Fabric"
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // Lets Gradle auto-provision a JDK toolchain if one isn't present.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "minecraft-military"

// Standalone blast, shockwave, volumetric plume, EMP, and radiation engine (outputs overpressure.jar).
include(":overpressure:core")
include(":overpressure:fabric")

// Civilian cables, power grid, industrial machines, concrete/blast doors, lighting & SMR tech (outputs modern_engineering.jar).
include(":modern-engineering:core")
include(":modern-engineering:fabric")

// Military radars, guided missiles, FPV/strike drones, air defence & weapons-grade nuclear warheads (outputs modern_warfare.jar).
include(":modern-warfare:core")
include(":modern-warfare:fabric")

// Standalone long-range speed-of-sound propagation, OpenAL Soft EFX & directional terrain slap-back engine (outputs acoustics.jar).
include(":acoustics:core")
include(":acoustics:fabric")
