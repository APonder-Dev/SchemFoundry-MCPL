rootProject.name = "SchemFoundry"

include("api", "plugin")

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/") { name = "papermc" }
        maven("https://maven.enginehub.org/repo/") { name = "enginehub" }
        maven("https://dependency.download/releases") {
            name = "factionsuuid"
            content { includeGroup("dev.kitteh") }
        }
        maven("https://jitpack.io") {
            name = "jitpack"
            content {
                includeGroup("com.github.MilkBowl")
                includeGroup("com.github.GriefPrevention")
                includeGroup("com.github.angeschossen")
                includeGroup("com.github.Zrips")
            }
        }
        maven("https://repo.extendedclip.com/releases/") {
            name = "placeholderapi"
            content { includeGroup("me.clip") }
        }
        maven("https://repo.glaremasters.me/repository/towny/") {
            name = "towny"
            content { includeGroup("com.palmergames.bukkit.towny") }
        }
        maven("https://repo.glaremasters.me/repository/bloodshot/") {
            name = "griefdefender"
            content { includeGroup("com.griefdefender") }
        }
        maven("https://repo.codemc.org/repository/maven-public/") {
            name = "codemc"
            content { includeGroup("world.bentobox") }
            // BentoBox 2.7.0's POM declares version 2.7.0-SNAPSHOT; use the jar alone (compile-only, non-transitive).
            metadataSources { artifact() }
        }
    }
}
