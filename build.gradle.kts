
import org.gradle.api.publish.maven.MavenPublication

plugins {
    id("com.gtnewhorizons.gtnhconvention")
    jacoco
    id("org.sonarqube") version "7.3.1.8318"
}

val hqaTools = tasks.register<Zip>("hqaTools") {
    group = "build"
    description = "Package the hqa CLI, client/server supervisor, report verifier and offline structure checker"
    archiveBaseName.set("horizonqa")
    archiveVersion.set(project.version.toString())
    archiveClassifier.set("tools")
    destinationDirectory.set(layout.buildDirectory.dir("libs"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    from("scripts") {
        include("client-tests/build.gradle", "client-tests/settings.gradle", "client-test-isolation.init.gradle")
        into("scripts")
    }
    from("tools") {
        include("hqa", "verify-client-reports.py", "README.md", "__init__.py", "hqa_fixture/*.py", "hqa_cli/*.py")
        filesMatching("hqa") { permissions { unix("rwxr-xr-x") } }
        into("tools")
    }
    from("LICENSE")
}

tasks.named("assemble") { dependsOn(hqaTools) }
plugins.withId("maven-publish") {
    extensions.configure<PublishingExtension> {
        publications.withType<MavenPublication>().configureEach {
            artifact(hqaTools) { classifier = "tools" }
        }
    }
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)

    reports {
        xml.required.set(true)
        csv.required.set(false)
        html.required.set(true)
    }
}

tasks.named("sonar") {
    dependsOn(tasks.jacocoTestReport)
}

sonar {
    properties {
        property("sonar.projectKey", "GTNewHorizons_Horizon-QA")
        property("sonar.organization", "gtnewhorizons")
    }
}

allprojects {
    tasks.withType<Javadoc>().configureEach {
        // Validate existing comments without requiring one for every public test or parameter.
        (options as StandardJavadocDocletOptions).addBooleanOption("Xdoclint:all,-missing", true)
    }
}

tasks.withType<Javadoc>().configureEach {
    val javadocOptions = options as StandardJavadocDocletOptions
    // Resolve dependencies from bytecode even when their API JARs also contain Java sources
    javadocOptions.addStringOption("sourcepath", sourceSets.main.get().allJava.srcDirs.joinToString(File.pathSeparator) { it.absolutePath })

    javadocOptions.encoding = "UTF-8"
    javadocOptions.charSet = "UTF-8"

    javadocOptions.windowTitle = "Horizon-QA v${project.version} API Documentation"
    javadocOptions.docTitle = "<h1>Horizon-QA Testing Framework - v${project.version}</h1>"

    javadocOptions.quiet()
}

// The java17Dependencies configuration in subprojects requires rfgDeobfuscatorTransformed=true when
// resolving variants. External JARs acquire this attribute through the RFG deobfuscator transform,
// but local project dependencies (devOnlyNonPublishable(project(":"))) bypass that transform.
// Declare the attribute on runtimeElements variants so Gradle can disambiguate them.
afterEvaluate {
    val rfgDeobfAttr = org.gradle.api.attributes.Attribute.of("rfgDeobfuscatorTransformed", Boolean::class.javaObjectType)
    configurations["runtimeElements"].attributes {
        attribute(rfgDeobfAttr, true)
    }
}
