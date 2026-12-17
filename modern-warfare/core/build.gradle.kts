plugins {
    `java-library`
}

group = "com.conasg.modernwarfare"
version = "0.1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
}

repositories {
    mavenCentral()
}

dependencies {
    // Shared pure-Java engineering & tactical UX framework (zero Minecraft imports).
    implementation(project(":modern-engineering:core"))

    // The domain core has NO Minecraft dependencies. Tests use JUnit 5 only.
    testImplementation(platform("org.junit:junit-bom:5.11.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

tasks.register<JavaExec>("runUxSandbox") {
    group = "verification"
    description = "Launch the standalone non-Minecraft Tactical UX Sandbox (or export PNG previews with --args=\"--export <dir>\")."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.conasg.modernwarfare.core.ui.TacticalUxSandbox")
}
