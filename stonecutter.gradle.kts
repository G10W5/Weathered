import org.gradle.api.file.DuplicatesStrategy
import org.gradle.jvm.tasks.Jar

plugins {
    id("dev.kikugie.stonecutter")
    id("net.fabricmc.fabric-loom") version "1.19.7" apply false
    id("net.neoforged.moddev") version "2.0.149" apply false
}

stonecutter active "26.1.2-fabric" /* [SC] DO NOT EDIT */

stonecutter.parameters {
    val loader = node.metadata.project.substringAfterLast('-')
    constants.match(loader, "fabric", "neoforge")
}

val modId = project.property("mod_id") as String
val modVersion = project.property("mod_version") as String

val chiseledBuild = tasks.register("chiseledBuild") {
    group = "project"
    dependsOn(stonecutter.tasks.names("build").map { it.values })
}

val packageFabricUniversalJar = tasks.register<Jar>("packageFabricUniversalJar") {
    group = "build"
    dependsOn(chiseledBuild)
    archiveFileName.set("$modId-$modVersion-fabric-universal.jar")
    destinationDirectory.set(layout.buildDirectory.dir("libs"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(zipTree(project(":26.1.2-fabric").layout.buildDirectory.file("libs/$modId-$modVersion+26.1.2-fabric.jar")))
}

val packageNeoForgeUniversalJar = tasks.register<Jar>("packageNeoForgeUniversalJar") {
    group = "build"
    dependsOn(chiseledBuild)
    archiveFileName.set("$modId-$modVersion-neoforge-universal.jar")
    destinationDirectory.set(layout.buildDirectory.dir("libs"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(zipTree(project(":26.1.2-neoforge").layout.buildDirectory.file("libs/$modId-$modVersion+26.1.2-neoforge.jar")))
}

val packageCombinedUniversalJar = tasks.register<Jar>("packageCombinedUniversalJar") {
    group = "build"
    dependsOn(chiseledBuild)
    archiveFileName.set("$modId-$modVersion-universal.jar")
    destinationDirectory.set(layout.buildDirectory.dir("libs"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    // Merge Fabric + NeoForge universal jars (unobfuscated MC 26.1.2 - 26.3 share identical common bytecode)
    from(zipTree(project(":26.1.2-fabric").layout.buildDirectory.file("libs/$modId-$modVersion+26.1.2-fabric.jar")))
    from(zipTree(project(":26.1.2-neoforge").layout.buildDirectory.file("libs/$modId-$modVersion+26.1.2-neoforge.jar"))) {
        exclude("META-INF/MANIFEST.MF")
    }
}

tasks.register("buildUniversalJars") {
    group = "build"
    dependsOn(packageFabricUniversalJar, packageNeoForgeUniversalJar, packageCombinedUniversalJar)
}
