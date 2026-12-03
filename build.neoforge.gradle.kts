plugins {
    id("net.neoforged.moddev")
    id("dev.kikugie.stonecutter")
}

val mcVersion = stonecutter.current.version
val modId = project.property("mod_id") as String
val modName = project.property("mod_name") as String
val modVersion = project.property("mod_version") as String
val modDescription = project.property("mod_description") as String
val modAuthors = project.property("mod_authors") as String
val modLicense = project.property("mod_license") as String
val neoforgeVersion = project.property("neoforge_version") as String
val loaderVersionRange = project.property("loader_version_range") as String
val mcMin = project.property("mc_min") as String
val mcMax = project.property("mc_max") as String

base {
    archivesName.set(modId)
}

version = "$modVersion+$mcVersion-neoforge"
group = project.property("maven_group") as String

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
    withSourcesJar()
}

repositories {
    mavenCentral()
    maven("https://maven.neoforged.net/releases/")
}

neoForge {
    version = neoforgeVersion

    runs {
        create("client") {
            client()
        }
        create("server") {
            server()
        }
    }

    mods {
        create(modId) {
            sourceSet(sourceSets["main"])
        }
    }

    unitTest {
        enable()
        testedMod.set(mods[modId])
    }
}

dependencies {
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    exclude("fabric.mod.json")
    val props = mapOf(
        "mod_id" to modId,
        "mod_name" to modName,
        "mod_version" to modVersion,
        "mod_description" to modDescription,
        "mod_authors" to modAuthors,
        "mod_license" to modLicense,
        "minecraft_version" to mcVersion,
        "minecraft_version_range" to "[$mcMin,$mcMax)",
        "neoforge_version" to neoforgeVersion,
        "neoforge_version_range" to "[26.1,)",
        "loader_version_range" to loaderVersionRange
    )
    inputs.properties(props)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand(props)
    }
}
