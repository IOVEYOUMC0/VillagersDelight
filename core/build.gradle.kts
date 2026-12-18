plugins {
    id("java")
}

group = "com.huidu.villagersdelight"
apply(from = "../gradle/plugin-version.gradle.kts")

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.momirealms.net/releases/")
}

// CraftEngine is resolved from Maven. Overridable so a compatibility check can build the same sources
// against another release without editing this file:  gradlew build -PceVersion=26.8.2
val ceVersion = providers.gradleProperty("ceVersion").getOrElse("26.9.1")

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.5-R0.1-SNAPSHOT")
    compileOnly("org.jetbrains:annotations:26.1.0")
    // CraftEngine from the official Maven repository.
    compileOnly("net.momirealms:craft-engine-bukkit:$ceVersion")
    // The bukkit artifact no longer bundles core, so the core classes come from their own jar.
    compileOnly("net.momirealms:craft-engine-core:$ceVersion")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
    // Categories that can point at a real defect rather than a style preference: a switch that falls through by
    // accident, a finally that cannot complete normally, a constant division by zero, an empty statement after an
    // if, a confusing overload, an override that drops a synchronized method's guarantee, and use of an api that
    // is marked for removal. Reported as warnings, not errors.
    options.compilerArgs.addAll(listOf(
        "-Xlint:deprecation",
        "-Xlint:removal",
        "-Xlint:fallthrough",
        "-Xlint:finally",
        "-Xlint:divzero",
        "-Xlint:empty",
        "-Xlint:overloads",
        "-Xlint:synchronization",
    ))
}

tasks.jar {
    archiveBaseName.set("villagersdelight-core")
}

// Addon-facing artifact: only the public api package. Other plugins can compileAgainst this jar
// without pulling in the core plugin/NMS implementation or CraftEngine classes.
val apiJar by tasks.registering(Jar::class) {
    archiveBaseName.set("villagersdelight-core")
    archiveClassifier.set("api")
    from(sourceSets.getByName("main").output) {
        include("com/huidu/villagersdelight/api/**")
    }
}

tasks.assemble {
    dependsOn(apiJar)
}

configurations.testImplementation {
    extendsFrom(configurations.compileOnly.get())
}

val checkFoodRules = tasks.register<JavaExec>("checkFoodRules") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.huidu.villagersdelight.core.VillagerFoodRulesCheck")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    enableAssertions = true
}

// The mirror factory lookup that keeps the shared nms-common sources compilable against both the
// pre-26.3 and the 26.3 dev bundles. CraftItemStack itself only exists on a server, so this check
// drives the resolution against stand-in classes instead - see CraftItemStackMirrorCheck.
val checkCraftMirror = tasks.register<JavaExec>("checkCraftMirror") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.huidu.villagersdelight.core.CraftItemStackMirrorCheck")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    enableAssertions = true
}

// The NMS layers withdraw exactly the behaviour classes and sensors they injected, and they record them while
// they inject: the shared behaviour sources are relocated into a layer-specific package, so a withdrawal that
// rebuilds the class names misses most of them. The check reads the shared injector source, so it does not depend
// on any one layer's classpath.
val checkBehaviorWithdraw = tasks.register<JavaExec>("checkBehaviorWithdraw") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.huidu.villagersdelight.core.VillagerBehaviorWithdrawCheck")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    enableAssertions = true
}

val checkServerCompatibility = tasks.register<JavaExec>("checkServerCompatibility") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.huidu.villagersdelight.core.ServerCompatibilityCheck")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    enableAssertions = true
}

val checkApi = tasks.register<JavaExec>("checkApi") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.huidu.villagersdelight.core.VillagersDelightApiCheck")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    enableAssertions = true
}

val checkCommandFeedback = tasks.register<JavaExec>("checkCommandFeedback") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.huidu.villagersdelight.core.CommandFeedbackCheck")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    enableAssertions = true
}

val checkCropRegistryReload = tasks.register<JavaExec>("checkCropRegistryReload") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.huidu.villagersdelight.core.CropRegistryReloadCheck")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    enableAssertions = true
}

val checkHarvestStatistics = tasks.register<JavaExec>("checkHarvestStatistics") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.huidu.villagersdelight.core.HarvestStatisticsCheck")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    enableAssertions = true
}

tasks.check {
    dependsOn(checkFoodRules, checkCraftMirror, checkBehaviorWithdraw, checkServerCompatibility, checkApi,
        checkCropRegistryReload, checkCommandFeedback, checkHarvestStatistics)
}
