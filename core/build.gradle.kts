import org.gradle.api.tasks.PathSensitivity

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    jvmToolchain(17)
}

tasks.test {
    // CatalogAssetTest reads ../assets via java.io.File, which Gradle does not
    // track as a task input: with a warm build cache the task goes UP-TO-DATE
    // while only assets changed, and a stale catalog ships green (hid the
    // December syms/methods drift on main). Track the assets dir explicitly.
    inputs.dir(rootDir.resolve("assets")).withPathSensitivity(PathSensitivity.NONE)
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0")
    testImplementation(kotlin("test"))
}
