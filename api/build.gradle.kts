plugins {
    `java-library`
    `maven-publish`
}

description = "SchemFoundry public API (compile-only artifact for integrating plugins)"

dependencies {
    // Lowest supported API baseline; the API only uses long-stable Bukkit types.
    compileOnly(libs.paper.api.baseline)
}

java {
    withJavadocJar()
}

publishing {
    publications {
        create<MavenPublication>("api") {
            artifactId = "schemfoundry-api"
            from(components["java"])
        }
    }
}
