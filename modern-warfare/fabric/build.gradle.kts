plugins {
    id("net.fabricmc.fabric-loom")
}

val modId = "modern_warfare"

group = "com.conasg.modernwarfare"
version = "0.1.0+26.3"

base {
    archivesName = modId
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
    withSourcesJar()
}

// Compile the pure-Java :core source directly into this mod jar, keeping :core standalone
// with its own fast JUnit 5 suite and zero Minecraft imports.
val voicechatStub = sourceSets.create("voicechatStub") {
    java.srcDir("src/voicechatStub/java")
}

sourceSets {
    named("main") {
        java.srcDir(project(":modern-warfare:core").file("src/main/java"))
        compileClasspath += voicechatStub.output
    }
}

repositories {
    mavenLocal()
    maven("https://maven.fabricmc.net/") {
        name = "Fabric"
    }
    mavenCentral()
}

loom {
    splitEnvironmentSourceSets()

    mods {
        create(modId) {
            sourceSet(sourceSets["main"])
            sourceSet(sourceSets["client"])
        }
    }

    runs {
        named("client") {
            client()
            displayName = "Fabric Client"
            generateRunConfig = true
            runDirectory = project.layout.projectDirectory.dir("run")
        }
        named("server") {
            server()
            displayName = "Fabric Server"
            generateRunConfig = true
            runDirectory = project.layout.projectDirectory.dir("run-server")
        }
    }
}

fabricApi {
    configureTests {
        createSourceSet = false
        modId = modId
        eula = true
        enableGameTests = true
        enableClientGameTests = false
        clearRunDirectory = true
    }
}

dependencies {
    minecraft("com.mojang:minecraft:26.3")
    implementation("net.fabricmc:fabric-loader:0.20.1")
    implementation("net.fabricmc.fabric-api:fabric-api:0.166.2+26.3")

    // Team Reborn Energy API (bundled by Create: Crafts & Additions on Hyperborea,
    // and JiJ'd here so Ordnance also runs standalone).
    implementation("teamreborn:energy:5.0.0")
    include("teamreborn:energy:5.0.0")

    // Acoustics: long-range speed-of-sound propagation, OpenAL Soft EFX, SPR-hybrid & directional slap-back echoes.
    implementation(project(":acoustics:fabric"))

    // Overpressure: standalone blast, shockwave, volumetric plume, EMP, and radiation engine.
    implementation(project(":overpressure:fabric"))

    // Modern Engineering: physical power & data cables, industrial machines, wireless links, and monitors.
    implementation(project(":modern-engineering:fabric"))
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") {
        expand("version" to project.version)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 25
}
