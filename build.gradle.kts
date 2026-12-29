plugins {
    java
    alias(libs.plugins.shadow)
}

group = "io.loyloy.nicky"
version = "2.1.0"
description = "Simple SQL nickname plugin for Paper"

java {
    // Paper's API class files are major version 69 (Java 25), so the
    // compiler has to be at least 25 to read them.
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

dependencies {
    // Provided by the server. Brings Adventure, Gson, Guava and slf4j along
    // with it.
    compileOnly(libs.paper.api)

    // Soft dependency -- Nicky registers a placeholder expansion only when
    // PlaceholderAPI is present.
    compileOnly(libs.placeholderapi)

    // Shaded. Paper bundles a Postgres driver for nobody; LuckPerms and LiteBans
    // each fetch and isolate their own. Carrying ours keeps the plugin working
    // regardless of what else is installed.
    implementation(libs.hikaricp)
    implementation(libs.postgresql)

    testImplementation(libs.paper.api)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test {
    useJUnitPlatform()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 25
    options.compilerArgs.addAll(listOf("-Xlint:all", "-parameters"))
}

tasks.processResources {
    val props = mapOf("version" to version)
    inputs.properties(props)
    filesMatching("paper-plugin.yml") { expand(props) }
}

tasks.shadowJar {
    archiveClassifier = ""

    // LuckPerms relocates its own copy of pgjdbc and LiteBans isolates its
    // driver in a private classloader; ours stays under our package for the
    // same reason. NicknameStore passes the relocated SSL factory name to the
    // driver, so nothing in config.yml has to know about this.
    listOf(
        "com.zaxxer.hikari",
        "org.postgresql",
    ).forEach { relocate(it, "io.loyloy.nicky.lib.$it") }

    dependencies {
        // Paper provides slf4j; a second copy breaks logging.
        exclude(dependency("org.slf4j:.*"))
        // Compile-time-only annotation stubs pulled in transitively.
        exclude(dependency("org.checkerframework:.*"))
    }

    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/maven/**")

    // The service-file transformer has to see every copy of
    // META-INF/services/java.sql.Driver before it can merge them. Of everything
    // else one copy is enough, and with two the jar comes out different every time.
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    filesMatching("META-INF/services/**") { duplicatesStrategy = DuplicatesStrategy.INCLUDE }
    mergeServiceFiles()
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

tasks.jar {
    // Only the shaded jar is installable; keep the thin one out of the way.
    archiveClassifier = "thin"
}
