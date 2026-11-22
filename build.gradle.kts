import org.springframework.boot.gradle.tasks.bundling.BootJar
import java.nio.file.Files
import java.nio.file.StandardCopyOption

plugins {
    java
    // https://plugins.gradle.org/plugin/org.springframework.boot
    id("org.springframework.boot") version "4.2.0"
    // https://plugins.gradle.org/plugin/io.spring.dependency-management
    id("io.spring.dependency-management") version "1.1.7"
    // https://plugins.gradle.org/plugin/org.flywaydb.flyway
    id("org.flywaydb.flyway") version "13.13.0"
    // https://plugins.gradle.org/plugin/io.github.ben-manes.versions
    id("io.github.ben-manes.versions") version "0.67.0"
}

// Version Constants
val springBootVersion = "4.2.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

group = "dev.freitas"
version = "0.1.2"

// Offline module-importer source set. Its Anthropic-SDK + PDFBox dependencies live ONLY here, so the
// bot's main/bootJar classpath stays API-key-free. Run via the `importModule` task below.
sourceSets {
    create("importer") {
        java.srcDir("src/importer/java")
        compileClasspath += sourceSets["main"].output
        runtimeClasspath += sourceSets["main"].output
    }
}

// Let the importer see the main app's libraries (Jackson, SLF4J) in addition to its own.
val importerImplementation = configurations.getByName("importerImplementation") {
    extendsFrom(configurations.implementation.get())
}

repositories {
    mavenCentral()
}

dependencies {
    // Spring Boot: DI, configuration binding, blocking JDBC persistence. No webflux/r2dbc —
    // this is a single-player text game; Java 25 virtual threads make blocking JDBC safe under
    // concurrent command handling, so the reactive stack from ukulele is unnecessary here.
    implementation("org.springframework.boot:spring-boot-starter:$springBootVersion")
    implementation("org.springframework.boot:spring-boot-starter-data-jdbc:$springBootVersion")
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor:$springBootVersion")

    // Optional web interface (gated by config.web.enabled): REST API + Discord-OAuth login.
    // Additive — the JDA bot still runs in the same process.
    implementation("org.springframework.boot:spring-boot-starter-web:$springBootVersion")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-client:$springBootVersion")

    // https://github.com/discord-jda/JDA  — Discord gateway + slash commands (no audio module used).
    implementation("net.dv8tion:JDA:6.7.0") {
        exclude(module = "opus-java")
    }

    // https://mvnrepository.com/artifact/com.h2database/h2
    runtimeOnly("com.h2database:h2:2.5.252")
    // https://mvnrepository.com/artifact/org.flywaydb/flyway-core
    implementation("org.flywaydb:flyway-core:13.13.0")
    // Spring Boot 4 split autoconfigurations into per-feature modules; Flyway's lives here. Without
    // it, migrations silently never run and the schema is never created.
    implementation("org.springframework.boot:spring-boot-flyway:$springBootVersion")
    // https://github.com/ben-manes/caffeine — per-player save cache (mirrors ukulele's pattern).
    implementation("com.github.ben-manes.caffeine:caffeine:3.3.1")

    // Jackson 3 (managed by Spring Boot 4 BOM to keep jackson-core/databind aligned).
    // Used to (de)serialize game state to JSON blobs and to load authored content files.
    implementation("tools.jackson.core:jackson-databind")

    testImplementation("org.springframework.boot:spring-boot-starter-test:$springBootVersion")
    // https://mvnrepository.com/artifact/org.junit.jupiter/junit-jupiter
    testImplementation("org.junit.jupiter:junit-jupiter")
    // Spring Security test support — oauth2Login() request post-processor for MockMvc web tests.
    testImplementation("org.springframework.security:spring-security-test")

    // Offline importer only (kept off the bot classpath):
    // https://github.com/anthropics/anthropic-sdk-java — PDF -> module.json conversion via Claude.
    importerImplementation("com.anthropic:anthropic-java:2.52.0")
    // https://github.com/googleapis/google-genai-java — PDF -> module.json conversion via Gemini.
    importerImplementation("com.google.genai:google-genai:1.64.0")
    // https://mvnrepository.com/artifact/org.apache.pdfbox/pdfbox — page count / size guard for big PDFs.
    importerImplementation("org.apache.pdfbox:pdfbox:3.0.8")
}

// One-time, offline PDF -> content/modules/<name>.json conversion. Needs ANTHROPIC_API_KEY.
// Usage: ./gradlew importModule --args="--pdf=B2.pdf --name=keep"
tasks.register<JavaExec>("importModule") {
    group = "application"
    description = "Convert a (FineReader searchable) PDF or text export of a B/X module into module.json."
    classpath = sourceSets["importer"].runtimeClasspath
    mainClass.set("dev.freitas.delve.importer.ImporterMain")
}

tasks.withType<BootJar> {
    archiveFileName.set("delve.jar")
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    val outputJar = archiveFile
    val rootJar = layout.projectDirectory.file("delve.jar")
    doLast {
        // Copy the jar to the project root so the Dockerfile (and users) can find it easily.
        Files.copy(
            outputJar.get().asFile.toPath(),
            rootJar.asFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
        )
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    jvmArgs("-XX:+EnableDynamicAgentLoading", "-Xshare:off")
}

tasks.withType<org.springframework.boot.gradle.tasks.run.BootRun> {
    jvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}
