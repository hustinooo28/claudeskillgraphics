// A newer R8 than AGP 8.7 bundles: LiteRT-LM (Bitzy's AI) ships Java 25 class files, which older R8 can't read.
buildscript {
    repositories { google() }
    dependencies { classpath("com.android.tools:r8:9.5.34") }
}

plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.4.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.20" apply false
}
