plugins {
    java
}

group = "com.kernox"
version = "1.0.0"

repositories {
    mavenCentral()
}

dependencies {
    // Provided by Burp at runtime - never bundled into the jar.
    compileOnly("net.portswigger.burp.extensions:montoya-api:2025.5")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(17)
}

tasks.jar {
    archiveFileName.set("kernox-${project.version}.jar")
}
