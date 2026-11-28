// Command-line front end: parses a .http file and runs its requests.
plugins {
    kotlin("jvm")
    application
}

dependencies {
    implementation(project(":adapters"))
    testImplementation(project(":mock-server"))
    testImplementation(kotlin("test"))
}

application {
    mainClass.set("com.dan323.httpclient.cli.MainKt")
    applicationName = "httpc"
}

// Command-line transcripts in the user guide: GuideTranscripts runs each `<!-- transcript: httpc ... -->` command of the
// pages below against the mock server and writes the real output into the page. Not part of `test` or `check`.
val guidePages = listOf("docs/guide/cli.md").map { rootProject.layout.projectDirectory.file(it).asFile }
tasks.test { exclude("**/GuideTranscripts*") }
tasks.register<Test>("guideTranscripts") {
    group = "documentation"
    description = "Fills the httpc transcripts of the user guide with real output."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*.GuideTranscripts") }
    systemProperty("guide.pages", guidePages.joinToString(File.pathSeparator) { it.path })
    systemProperty("guide.samples.dir", rootProject.layout.projectDirectory.dir("samples").asFile.path)
    outputs.upToDateWhen { false }
}
