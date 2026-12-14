plugins {
    id("net.fabricmc.fabric-loom")
    `maven-publish`
}

val modId = "overpressure"

group = "com.conasg.overpressure"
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

// Compile the pure-Java :core sources directly into the mod jar so downstream mods
// get both API and runtime in a single artifact while :core stays fast and standalone.
sourceSets {
    named("main") {
        java.srcDir(project(":overpressure:core").file("src/main/java"))
    }
}

repositories {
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
            displayName = "Overpressure Fabric Client"
            generateRunConfig = true
            runDirectory = project.layout.projectDirectory.dir("run")
        }
        named("server") {
            server()
            displayName = "Overpressure Fabric Server"
            generateRunConfig = true
            runDirectory = project.layout.projectDirectory.dir("run-server")
        }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:26.3")
    implementation("net.fabricmc:fabric-loader:0.20.1")
    implementation("net.fabricmc.fabric-api:fabric-api:0.166.2+26.3")

    // Acoustics: long-range speed-of-sound propagation, OpenAL Soft EFX, SPR-hybrid & directional slap-back echoes.
    implementation(project(":acoustics:fabric"))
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
