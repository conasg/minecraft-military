plugins {
    id("net.fabricmc.fabric-loom")
    `maven-publish`
}

val modId = "modern_engineering"
val modVersion = providers.gradleProperty("mod_version").get()
val minecraftVersion = providers.gradleProperty("minecraft_version").get()
val fabricLoaderVersion = providers.gradleProperty("fabric_loader_version").get()
val fabricApiVersion = providers.gradleProperty("fabric_api_version").get()

group = "com.conasg.modernengineering"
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
sourceSets {
    named("main") {
        java.srcDir(project(":modern-engineering:core").file("src/main/java"))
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
        this.modId = "modern_engineering"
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

    // Team Reborn Energy API (native interop with Modern Warfare & Create: Crafts & Additions, JiJ'd standalone)
    implementation("teamreborn:energy:5.0.0")
    include("teamreborn:energy:5.0.0")

    // Overpressure: standalone blast, EMP, and radiation engine for uranium/centrifuge/SMR safety
    implementation(project(":overpressure:fabric"))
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

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            artifactId = modId
            from(components["java"])
        }
    }
}

// Expose the full split-environment Fabric mod jar (main + client) to composite builds (includeBuild)
configurations.named("apiElements") {
    outgoing.variants.clear()
    outgoing.artifacts.clear()
    outgoing.artifact(tasks.named("jar"))
}
configurations.named("runtimeElements") {
    outgoing.variants.clear()
    outgoing.artifacts.clear()
    outgoing.artifact(tasks.named("jar"))
}
