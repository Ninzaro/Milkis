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

    implementation(libs.postgresql)
    implementation(libs.flyway.core)
    implementation(libs.flyway.database.postgresql)
    implementation(libs.jackson.module.kotlin)

    testImplementation(project(":modules:testfixtures"))
    testImplementation(libs.spring.boot.starter.test)
}
