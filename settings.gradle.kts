rootProject.name = "Lavalink-Parent"

include(":Lavalink-Server")
include(":protocol")
include(":plugin-api")

project(":Lavalink-Server").projectDir = file("$rootDir/LavalinkServer")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            spring()
            voice()
            metrics()
            common()
            other()
        }
    }
}

fun VersionCatalogBuilder.spring() {
    version("spring-boot", "4.2.0")

    library("spring-cloud-config", "org.springframework.cloud", "spring-cloud-starter-config").version("5.1.0")

    library("spring-boot", "org.springframework.boot", "spring-boot").versionRef("spring-boot")
    library("spring-boot-webmvc", "org.springframework.boot", "spring-boot-starter-webmvc").versionRef("spring-boot")
    library("spring-boot-websocket", "org.springframework.boot", "spring-boot-starter-websocket").versionRef("spring-boot")
    library("spring-boot-test", "org.springframework.boot", "spring-boot-starter-test").versionRef("spring-boot")
    library("spring-boot-webmvc-test", "org.springframework.boot", "spring-boot-starter-webmvc-test").versionRef("spring-boot")

    bundle("spring", listOf("spring-boot-websocket"))
}

fun VersionCatalogBuilder.voice() {
    version("lavaplayer", "2.2.7")
    version("koe", "3.1.0")

    library("lavaplayer", "dev.arbjerg", "lavaplayer").versionRef("lavaplayer")
    library("lavaplayer-ip-rotator", "dev.arbjerg", "lavaplayer-ext-youtube-rotator").versionRef("lavaplayer")
    library("lavadsp", "dev.arbjerg", "lavadsp").version("0.7.8")

    library("koe", "moe.kyokobot.koe", "core").versionRef("koe")
    library("koe-udpqueue", "moe.kyokobot.koe", "ext-udpqueue").versionRef("koe")


	version("libdave", "0.2.0")
	library("libdave-impl-ffm", "moe.kyokobot.libdave", "impl-ffm").versionRef("libdave")
	val libDavePlatforms = listOf("linux-x86-64", "linux-x86", "linux-aarch64", "linux-arm", "linux-musl-x86-64", "linux-musl-x86", "linux-musl-aarch64", "linux-musl-arm", "win-x86-64", "win-x86", "win-aarch64", "darwin")
	libDavePlatforms.forEach {
        library("libdave-natives-$it", "moe.kyokobot.libdave", "natives-$it").versionRef("libdave")
    }
    bundle("libdave-natives", libDavePlatforms.map { "libdave-natives-$it" })

    version("udpqueue", "0.2.12")
	val platforms = listOf("linux-x86-64", "linux-x86", "linux-aarch64", "linux-arm", "linux-musl-x86-64", "linux-musl-aarch64", "win-x86-64", "win-x86", "win-aarch64", "darwin")
	platforms.forEach {
        library("udpqueue-native-$it", "club.minnced", "udpqueue-native-$it").versionRef("udpqueue")
    }
    bundle("udpqueue-natives", platforms.map { "udpqueue-native-$it" })
}

fun VersionCatalogBuilder.metrics() {
    version("prometheus", "1.10.0")

    library("metrics-core", "io.prometheus", "prometheus-metrics-core").versionRef("prometheus")
    library("metrics-jvm", "io.prometheus", "prometheus-metrics-instrumentation-jvm").versionRef("prometheus")
    library("metrics-textformats", "io.prometheus", "prometheus-metrics-exposition-textformats").versionRef("prometheus")

    bundle("metrics", listOf("metrics-core", "metrics-jvm", "metrics-textformats"))
}

fun VersionCatalogBuilder.common() {
    version("kotlin", "2.4.21")

    library("kotlin-reflect", "org.jetbrains.kotlin", "kotlin-reflect").versionRef("kotlin")
    library("kotlin-stdlib-jdk8", "org.jetbrains.kotlin", "kotlin-stdlib-jdk8").versionRef("kotlin")

    library("kotlinx-serialization-json", "org.jetbrains.kotlinx", "kotlinx-serialization-json").version("1.13.0")

    library("xmlutil-jdk", "io.github.pdvrieze.xmlutil", "core-jdk").version("1.0.2")
    library("xmlutil-serialization", "io.github.pdvrieze.xmlutil", "serialization-jvm").version("1.0.2")

    library("logback", "ch.qos.logback", "logback-classic").version("1.6.8")
    library("sentry-logback", "io.sentry", "sentry-logback").version("8.66.0")
    library("oshi", "com.github.oshi", "oshi-core").version("7.8.1")
}

fun VersionCatalogBuilder.other() {
    val mavenPublishPlugin = version("maven-publish-plugin", "0.37.0")

    plugin("maven-publish", "com.vanniktech.maven.publish").versionRef(mavenPublishPlugin)
    plugin("maven-publish-base", "com.vanniktech.maven.publish.base").versionRef(mavenPublishPlugin)
}
