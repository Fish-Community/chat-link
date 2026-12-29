import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

version = "1.0"

buildscript{
    repositories{
        mavenCentral()
    }
}

// Mindustry version to depend on.
// Valid values:
// - latest: depend on the latest release of mindustry
// - be: depend on the very latest commit of mindustry
// - v<number>: depend on a specific version
val mindustryVersion = "v160.9"
val kotlinVersion = "2.5.0"
val jdaVersion = "6.8.0"
val jdaKtxVersion = "0.15.0"
val discordWebhooksVersion = "0.8.4"
val slf4jVersion = "2.0.20"
val isWindows = System.getProperty("os.name").lowercase().contains("windows")
val modArtifactName = project.name

plugins{
    kotlin("jvm") version "2.5.0"
}

sourceSets.main{
    kotlin.srcDirs("src")
}

repositories{
    mavenCentral()

    // Downloads the dependencies JAR file from Mindustry releases; does not use any real repository. Surprisingly, this is the most reliable option.
    ivy{
        url = uri("https://github.com/")
        patternLayout{
            artifact(
                when(mindustryVersion){
                    "latest" -> "/[organisation]/[module]/releases/[revision]/download/dependencies.jar" // latest stable release
                    "be" -> "/[organisation]/[module]/releases/download/master/[revision].jar" // latest commit (BE)
                    else -> "/[organisation]/[module]/releases/download/[revision]/dependencies.jar" // specific release
                }
            )
        }
        metadataSources{ artifact() }

        content{
            if(mindustryVersion == "be"){
                // BE artifact version is always 'latest'
                includeVersion("Anuken", "MindustryBuilds", "latest")
            }else{
                includeVersion("Anuken", "Mindustry", mindustryVersion)
            }
        }
    }
}

dependencies{
    compileOnly(if(mindustryVersion == "be") "Anuken:MindustryBuilds:latest" else "Anuken:Mindustry:$mindustryVersion")
    implementation("net.dv8tion:JDA:$jdaVersion") {
        // Disable audio natives to reduce jar size
        exclude(module="opus-java")
        exclude(module="tink")
    }
    implementation("club.minnced:jda-ktx:$jdaKtxVersion") {
        exclude(module="opus-java")
        exclude(module="tink")
    }
    implementation("club.minnced:discord-webhooks:$discordWebhooksVersion")
    implementation("org.slf4j:slf4j-simple:$slf4jVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
}

tasks.withType<KotlinCompile>().configureEach{
    compilerOptions{
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

tasks.withType<JavaCompile>().configureEach{
    sourceCompatibility = "25"
    targetCompatibility = "25"
    options.release.set(25)
}

tasks.jar{
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    archiveFileName.set("${modArtifactName}.jar")

    from(configurations.runtimeClasspath.map{ config -> config.map{ if (it.isDirectory) it else zipTree(it) } })

    from(rootDir){
        include("plugin.hjson")
    }

    from("assets/"){
        include("**")
    }
}

val deploy = tasks.register("deploy", Jar::class){
    dependsOn(tasks.jar)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    archiveFileName.set("$modArtifactName.jar")

    from({
        listOf(
            zipTree("${layout.buildDirectory.get().asFile}/libs/${modArtifactName}.jar"),
        )
    })

    doLast{
        delete(
            "${layout.buildDirectory.get().asFile}/libs/${modArtifactName}.jar",
        )
    }
}
