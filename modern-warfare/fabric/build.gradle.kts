plugins {
    id("net.fabricmc.fabric-loom")
}

val modId = "modern_warfare"
val modVersion = providers.gradleProperty("mod_version").get()
val minecraftVersion = providers.gradleProperty("minecraft_version").get()
val fabricLoaderVersion = providers.gradleProperty("fabric_loader_version").get()
val fabricApiVersion = providers.gradleProperty("fabric_api_version").get()

group = "com.conasg.modernwarfare"
version = "$modVersion+$minecraftVersion"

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
        resources.srcDir(project(":modern-warfare:core").file("src/main/resources"))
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
            // Without a name the game picks a new one at each start, and with it a new player, who is in no team.
            // For a second player in another game: -PplayerName=Second
            programArgs("--username", providers.gradleProperty("playerName").getOrElse("Player"))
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
        this.modId = "modern_warfare"
        eula = true
        enableGameTests = true
        enableClientGameTests = false
        clearRunDirectory = true
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    implementation("net.fabricmc:fabric-loader:$fabricLoaderVersion")
    implementation("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

    // Team Reborn Energy API (bundled standalone via JiJ for cross-mod power interop).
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
