plugins {
    id("fabric-loom") version "1.15-SNAPSHOT"
    id("maven-publish")
}

version = "1.0.0"
group = "com.example.registryexporter"

base {
    archivesName = "registry-exporter"
}

val minecraftVersion = "1.21.11"
val fabricLoaderVersion = "0.18.4"
val fabricApiVersion = "0.141.3+1.21.11"
val javaVersion = JavaVersion.VERSION_21

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/") {
        name = "Fabric"
    }
}

dependencies {
    // Minecraft
    minecraft("com.mojang:minecraft:${minecraftVersion}")
    mappings("net.fabricmc:yarn:${minecraftVersion}+build.4:v2")

    // Fabric Loader
    modImplementation("net.fabricmc:fabric-loader:${fabricLoaderVersion}")

    // Fabric API (full API bundle — we only need a few modules but the bundle
    // is the simplest dependency for a client-side utility mod)
    modImplementation("net.fabricmc.fabric-api:fabric-api:${fabricApiVersion}")
}

java {
    sourceCompatibility = javaVersion
    targetCompatibility = javaVersion
    withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

tasks.processResources {
    inputs.property("version", version)
    inputs.property("minecraft_version", minecraftVersion)
    inputs.property("fabric_loader_version", fabricLoaderVersion)

    filesMatching("fabric.mod.json") {
        expand(
            "version" to version,
            "minecraft_version" to minecraftVersion,
            "fabric_loader_version" to fabricLoaderVersion
        )
    }
}

tasks.jar {
    from("LICENSE") {
        rename { "${it}_${base.archivesName.get()}" }
    }
}
