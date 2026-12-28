import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("org.jetbrains.dokka") version "2.3.1" apply false
    id("org.jetbrains.dokka-javadoc") version "2.3.1" apply false
    id("com.gorylenko.gradle-git-properties") version "4.0.2"
    id("org.springframework.boot") version "4.2.1" apply false
    id("com.adarshr.test-logger") version "4.0.0"
    id("org.jetbrains.kotlin.jvm") version "2.5.0"
    id("org.jetbrains.kotlin.plugin.allopen") version "2.5.0"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
    alias(libs.plugins.maven.publish.base) apply false
}

val (gitVersion, release) = versionFromGit()
logger.lifecycle("Version: $gitVersion (release: $release)")

allprojects {
    group = "lavalink"
    version = gitVersion

    repositories {
        mavenCentral() // main maven repo

        // Each group comes from its own repository only, so nobody can slip in a library under the same name elsewhere.
        // A SonaPlayer published to the local repository goes before the one JitPack builds from GitHub.
        exclusiveContent {
            forRepositories(mavenLocal(), maven("https://jitpack.io"))
            filter { includeGroup("com.github.SonaraHQ.SonaPlayer") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.lavalink.dev/releases") }
            filter { includeGroup("dev.arbjerg") }
        }
    }

    // Libraries like lavadsp depend on Lavaplayer's own artifacts. SonaPlayer has the same classes, so use it for
    // those too and keep a single copy on the classpath.
    configurations.configureEach {
        resolutionStrategy.dependencySubstitution {
            val sonaPlayer = "com.github.SonaraHQ.SonaPlayer"
            val sonaPlayerVersion = libs.versions.lavaplayer.get()
            listOf("lavaplayer", "lava-common", "lavaplayer-natives", "lavaplayer-ext-youtube-rotator").forEach {
                substitute(module("dev.arbjerg:$it")).using(module("$sonaPlayer:$it:$sonaPlayerVersion"))
            }
        }
    }
}

subprojects {
    tasks.withType<KotlinCompile> {
        compilerOptions.jvmTarget = JvmTarget.JVM_25
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
        options.compilerArgs.add("-Xlint:unchecked")
        options.compilerArgs.add("-Xlint:deprecation")
    }

    afterEvaluate {
        plugins.withId(libs.plugins.maven.publish.base.get().pluginId) {
            configure<PublishingExtension> {
                val mavenUsername = findProperty("MAVEN_USERNAME") as String?
                val mavenPassword = findProperty("MAVEN_PASSWORD") as String?
                if (!mavenUsername.isNullOrEmpty() && !mavenPassword.isNullOrEmpty()) {
                    repositories {
                        val snapshots = "https://maven.lavalink.dev/snapshots"
                        val releases = "https://maven.lavalink.dev/releases"

                        maven(if (release) releases else snapshots) {
                            credentials {
                                username = mavenUsername
                                password = mavenPassword
                            }
                        }
                    }
                } else {
                    logger.lifecycle("Not publishing to maven.lavalink.dev because credentials are not set")
                }
            }

            configure<MavenPublishBaseExtension> {
                coordinates(group.toString(), project.the<BasePluginExtension>().archivesName.get(), version.toString())
                val mavenCentralUsername = findProperty("mavenCentralUsername") as String?
                val mavenCentralPassword = findProperty("mavenCentralPassword") as String?
                if (!mavenCentralUsername.isNullOrEmpty() && !mavenCentralPassword.isNullOrEmpty()) {
                    publishToMavenCentral(false)
                    if (release) {
                        signAllPublications()
                    }
                } else {
                    logger.lifecycle("Not publishing to OSSRH due to missing credentials")
                }

                pom {
                    url = "https://github.com/lavalink-devs/Lavalink"

                    licenses {
                        license {
                            name = "MIT License"
                            url = "https://github.com/lavalink-devs/Lavalink/blob/main/LICENSE"
                        }
                    }

                    developers {
                        developer {
                            id = "freyacodes"
                            name = "Freya Arbjerg"
                            url = "https://www.arbjerg.dev"
                        }
                    }

                    scm {
                        url = "https://github.com/lavalink-devs/Lavalink/"
                        connection = "scm:git:git://github.com/lavalink-devs/Lavalink.git"
                        developerConnection = "scm:git:ssh://git@github.com/lavalink-devs/Lavalink.git"
                    }
                }
            }
        }
    }
}

fun versionFromGit(): Pair<String, Boolean> {
    val head = providers.exec { commandLine("git", "rev-parse", "HEAD") }.standardOutput.asText.get().trim()
    val headTag = providers.exec { commandLine("git", "tag", "--points-at", "HEAD") }.standardOutput.asText.get()
        .lineSequence()
        .firstOrNull { it.isNotBlank() }

    val clean = System.getenv("CI") != null || providers.exec { commandLine("git", "status", "--porcelain") }.standardOutput.asText.get().isBlank()
    if (!clean) {
        logger.lifecycle("Git state is dirty, version is a snapshot.")
    }

    return if (headTag != null && clean) headTag.trim() to true else "$head-SNAPSHOT" to false
}
