plugins {
    id("net.fabricmc.fabric-loom")
    id("dev.kikugie.stonecutter")
}

val mcVersion = stonecutter.current.version
val modId = project.property("mod_id") as String
val modName = project.property("mod_name") as String
val modVersion = project.property("mod_version") as String
val modDescription = project.property("mod_description") as String
val modAuthors = project.property("mod_authors") as String
val modLicense = project.property("mod_license") as String
val loaderVersion = project.property("loader_version") as String
val fabricLoaderMin = project.property("fabric_loader_min") as String
val fabricApiVersion = project.property("fabric_api_version") as String
val mcMin = project.property("mc_min") as String
val mcMax = project.property("mc_max") as String

base {
    archivesName.set(modId)
}

version = "$modVersion+$mcVersion-fabric"
group = project.property("maven_group") as String

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
    withSourcesJar()
}

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    implementation("net.fabricmc:fabric-loader:$loaderVersion")
    implementation("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    exclude("META-INF/neoforge.mods.toml")
    val props = mapOf(
        "mod_id" to modId,
        "mod_name" to modName,
        "mod_version" to modVersion,
        "mod_description" to modDescription,
        "mod_authors" to modAuthors,
        "mod_license" to modLicense,
        "minecraft_version" to mcVersion,
        "fabric_mc_range" to ">=$mcMin <$mcMax",
        "fabric_loader_min" to fabricLoaderMin,
        "loader_version" to loaderVersion,
        "fabric_api_version" to fabricApiVersion
    )
    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
}
