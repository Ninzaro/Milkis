plugins {
    `java-library`
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.spring.dependency.management)
}

dependencyManagement {
    imports {
        mavenBom(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES)
    }
}

dependencies {
    api(project(":modules:domain"))
    api(libs.spring.boot.starter.data.jdbc)

    api(libs.postgresql)
    api(libs.flyway.core)
    api(libs.flyway.database.postgresql)
    implementation(libs.jackson.module.kotlin)

    testImplementation(project(":modules:testfixtures"))
    testImplementation(libs.spring.boot.starter.test)
}

tasks.test {
    // Spring Boot pins Testcontainers 1.20, which asks for an API version that current Docker rejects
    systemProperty("api.version", "1.44")
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
