import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin (no Android) so the phrase parser's tests run fast on the JVM.
plugins {
    alias(libs.plugins.kotlin.jvm)
    // Gradle's own coverage plugin: ./gradlew :parser:jacocoTestReport.
    jacoco
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

dependencies {
    testImplementation(libs.junit)
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}
