// These patches apply to the build-plugin JVM graph only. Keep the dependency
// inventory/OSV scan enabled; no runtime exclusions or advisory exceptions.
buildscript {
    val patched = mapOf(
        "com.android.tools:r8" to "9.1.57",
        "com.google.guava:guava" to "33.7.2-jre",
        "com.google.protobuf:protobuf-java" to "3.25.8",
        "com.google.protobuf:protobuf-java-util" to "3.25.8",
        "commons-io:commons-io" to "2.22.0",
        "org.apache.commons:commons-compress" to "1.28.0",
        "org.bitbucket.b_c:jose4j" to "0.9.7",
        "org.jdom:jdom2" to "2.0.6.1"
    )
    configurations.classpath {
        resolutionStrategy.eachDependency {
            val version = when {
                requested.group == "io.netty" && requested.version?.startsWith("4.1.") == true -> "4.1.137.Final"
                requested.group == "io.netty" && requested.version?.startsWith("4.2.") == true -> "4.2.17.Final"
                requested.group == "org.bouncycastle" && requested.name.endsWith("-jdk18on") -> "1.85"
                requested.group == "com.google.protobuf" && requested.name.startsWith("protobuf-java") &&
                    requested.version?.startsWith("4.27.") == true -> "4.27.5"
                requested.group == "com.google.protobuf" && requested.name.startsWith("protobuf-java") &&
                    requested.version?.startsWith("4.") == true -> "4.28.2"
                else -> patched["${requested.group}:${requested.name}"]
            }
            if (version != null) {
                // Compare every numeric component, including security patches such as 2.0.6.1.
                // Raise old pins without downgrading newer transitive requests.
                val current = requested.version.orEmpty().substringBefore('-').split('.')
                    .map { it.toIntOrNull() ?: 0 }
                val minimum = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
                val difference = (0 until maxOf(current.size, minimum.size)).firstOrNull {
                    current.getOrElse(it) { 0 } != minimum.getOrElse(it) { 0 }
                }
                if (difference != null && current.getOrElse(difference) { 0 } < minimum.getOrElse(difference) { 0 }) {
                    useVersion(version)
                    because("Patched build-tool minimum; retained OSV inventory checks the resolved graph")
                }
            }
        }
    }
}

plugins {
    id("com.android.application") apply false
    id("org.jetbrains.kotlin.android") apply false
    id("com.google.devtools.ksp") apply false
    id("com.google.dagger.hilt.android") apply false
    id("org.jetbrains.kotlin.plugin.serialization") apply false
    id("org.jetbrains.kotlin.plugin.compose") apply false
}

// The POSIX launcher supplies an account-local output root for shared checkouts.
// IDEs and callers without this property retain the standard build directories.
providers.gradleProperty("shiftreport.buildRoot").orNull?.let { accountBuildRoot ->
    allprojects {
        val outputPath = if (path == ":") "root" else path.removePrefix(":").replace(':', '/')
        layout.buildDirectory.set(rootProject.file(accountBuildRoot).resolve(outputPath))
    }
}
