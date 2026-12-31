plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

// Robolectric descarga en tiempo de ejecución su `android-all-instrumented` desde Maven Central
// con su propio cliente HTTP, sin caché de Gradle ni reintentos.
val robolectricAndroidAll = listOf(
    "15-robolectric-12650502-i7",
    "6.0.1_r3-robolectric-r1-i7",
    "5.0.2_r3-robolectric-r0-i7",
).map { version ->
    configurations.detachedConfiguration(
        dependencies.create("org.robolectric:android-all-instrumented:$version"),
    ).apply { isTransitive = false }
}

val robolectricDepsDir = File(gradle.gradleUserHomeDir, "robolectric-deps/i7")

val syncRobolectricAndroidAll by tasks.registering(Sync::class) {
    robolectricAndroidAll.forEach { from(it) }
    into(robolectricDepsDir)
}

subprojects {
    tasks.withType<Test>().configureEach {
        dependsOn(rootProject.tasks.named("syncRobolectricAndroidAll"))
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", robolectricDepsDir.absolutePath)
    }
}
