plugins {
    `java-library`
    id("com.gradleup.shadow") version "9.6.1"
}

description = "SchemFoundry Paper plugin"

val integrationCompileOnly: Configuration by configurations.creating

dependencies {
    api(project(":api"))

    // MiniMessage + serializers are bundled and relocated (see shadowJar): Spigot has no Adventure, and the
    // relocated copy never conflicts with Paper's own Adventure.
    listOf(libs.adventure.minimessage, libs.adventure.legacy, libs.adventure.plain).forEach {
        implementation(it) { exclude(group = "org.jetbrains") }
    }

    compileOnly(libs.paper.api.baseline)
    integrationCompileOnly(libs.fawe.core) {
        exclude(group = "com.google.code.gson") // provided by Paper
    }
    integrationCompileOnly(libs.fawe.bukkit) { isTransitive = false }
    // Non-transitive: WorldGuard pins strict Guava/FastUtil versions that conflict with newer Paper APIs,
    // and FAWE already provides the WorldEdit API.
    integrationCompileOnly(libs.worldguard.bukkit) { isTransitive = false }
    integrationCompileOnly(libs.worldguard.core) { isTransitive = false }
    integrationCompileOnly(libs.kingdoms) { isTransitive = false }
    integrationCompileOnly(libs.vault) { isTransitive = false }
    // Optional integrations: compile-only, non-transitive, loaded only when the plugin is installed.
    listOf(libs.placeholderapi, libs.griefprevention, libs.lands, libs.towny, libs.residence, libs.bentobox,
        libs.griefdefender).forEach { integrationCompileOnly(it) { isTransitive = false } }

    testImplementation(platform(libs.junit.bom))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation(libs.mockito.core)
    testImplementation(libs.mockbukkit)
    testImplementation(libs.paper.api.mc263)
    testCompileOnly("org.jetbrains:annotations:26.0.2")
    // Pure math/transform classes of FAWE are exercised directly by unit tests.
    testImplementation(libs.fawe.core) { isTransitive = false }
}

configurations.compileOnly.get().extendsFrom(integrationCompileOnly)

// FactionsUUID 4.x is Java 25 bytecode (it targets Minecraft 26.1.2+), so its adapter lives in a separate
// source set compiled for Java 25 and is loaded reflectively only when FactionsUUID is installed.
val factions: SourceSet = sourceSets.create("factions") {
    compileClasspath += sourceSets.main.get().output
}
dependencies {
    "factionsCompileOnly"(libs.factionsuuid) { isTransitive = false }
    "factionsCompileOnly"(libs.paper.api.mc263)
    "factionsCompileOnly"(project(":api"))
}
tasks.named<JavaCompile>("compileFactionsJava") {
    javaCompiler.set(javaToolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    options.release.set(25)
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

// MockBukkit for 26.3 and the Paper 26.3 API are Java 25 class files, so tests compile and run on Java 25.
// The shipped classes stay Java 21 bytecode; the tests therefore also exercise them on a newer runtime.
val java25 = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) }
val javac25 = javaToolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(25)) }

tasks.named<JavaCompile>("compileTestJava") {
    javaCompiler.set(javac25)
    options.release.set(25)
}

tasks.test {
    javaLauncher.set(java25)
    useJUnitPlatform()
    maxHeapSize = "1g"
    // MockBukkit binds Material/registry state to the first mocked server; isolate test classes.
    forkEvery = 1
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = false
    }
    reports.junitXml.required.set(true)
}

// ---------------------------------------------------------------------------------------------
// Compile verification: the same main sources are compiled against newer Paper APIs so removed or
// changed API usage is caught at build time. This verifies source/API compatibility only; runtime
// compatibility is verified by the real-server smoke tests (scripts/smoke).
// ---------------------------------------------------------------------------------------------
data class CompatTarget(val name: String, val lib: Provider<MinimalExternalModuleDependency>, val java: Int)

val compatTargets = listOf(
    CompatTarget("paper1214", libs.paper.api.mc1214, 21),
    CompatTarget("paper12111", libs.paper.api.mc12111, 21),
    CompatTarget("paper263", libs.paper.api.mc263, 25),
    CompatTarget("paper264", libs.paper.api.mc264, 25), // beta API: move to a stable build once Paper publishes one
)

val compatTasks = compatTargets.map { target ->
    val cfg = configurations.create("compat_${target.name}") {
        isCanBeConsumed = false
        isCanBeResolved = true
        extendsFrom(integrationCompileOnly)
    }
    dependencies.add(cfg.name, target.lib)
    dependencies.add(cfg.name, project(":api"))
    tasks.register<JavaCompile>("compileCompat_${target.name}") {
        group = "verification"
        description = "Compiles main sources against ${target.name}"
        source = sourceSets.main.get().java
        classpath = cfg
        destinationDirectory.set(layout.buildDirectory.dir("compat/${target.name}"))
        javaCompiler.set(javaToolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(target.java)) })
        options.release.set(target.java)
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:-deprecation", "-Xlint:-removal", "-nowarn"))
    }
}

tasks.register("compatCompile") {
    group = "verification"
    description = "Compiles the plugin against every configured Paper API version"
    dependsOn(compatTasks)
}

tasks.check {
    dependsOn("compatCompile")
}

tasks.processResources {
    val props = mapOf("version" to project.version.toString())
    inputs.properties(props)
    filesMatching("plugin.yml") {
        expand(props)
    }
}

// The unshaded jar keeps the default "plugin" base name so it is never mistaken for the plugin jar.
tasks.jar {
    archiveClassifier.set("plain")
}

tasks.shadowJar {
    archiveBaseName.set("SchemFoundry")
    archiveClassifier.set("")
    relocate("net.kyori", "dev.aponder.schemfoundry.lib.kyori")
    mergeServiceFiles()
    // API classes come in through the api project dependency; FactionsUUID adapter and license are added here.
    from(factions.output)
    from(rootProject.file("LICENSE"))
    exclude("META-INF/maven/**", "META-INF/versions/*/module-info.class", "module-info.class")
    manifest {
        attributes(
            "Implementation-Title" to "SchemFoundry",
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to "Anthony Ponder",
            "License" to "GPL-3.0-only",
        )
    }
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}
