// Plugins déclarés ici (apply false) pour figer leurs versions sur tout le build.
// AGP 9 intègre Kotlin : pas de plugin org.jetbrains.kotlin.android à appliquer
// dans :app ; le déclarer ici force juste la version de KGP utilisée par AGP.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.google.services) apply false
}
