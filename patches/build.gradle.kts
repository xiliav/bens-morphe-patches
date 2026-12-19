import java.net.URI
import java.net.URLClassLoader
import java.security.MessageDigest

group = "io.github.xiliav.benspatches"

patches {
    about {
        name = "Ben's Morphe Patches"
        description = "Android app patches for use with Morphe Manager"
        source = "https://github.com/xiliav/bens-morphe-patches"
        author = "xiliav"
        contact = "https://github.com/xiliav/bens-morphe-patches/issues"
        website = "https://morphe.software/add-source?github=xiliav/bens-morphe-patches"
        license = "GPLv3"
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

// The catalog generator needs Gson and full Kotlin type names at runtime.
// These dependencies stay on its classpath and out of the patch bundle.
val patchListGeneratorClasspath = configurations.create("patchListGeneratorClasspath")

dependencies {
    compileOnly(libs.gson)
    patchListGeneratorClasspath(libs.gson)
    patchListGeneratorClasspath(kotlin("reflect", "2.4.21"))
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    useJUnit()
    testLogging {
        events("passed", "failed", "skipped")
    }
}

tasks.named("check") {
    dependsOn(":extensions:extension:testDebugUnitTest")
}

tasks {
    register<JavaExec>("generatePatchesList") {
        description = "Build patch with patch list"

        dependsOn(build)

        classpath = sourceSets["main"].runtimeClasspath + patchListGeneratorClasspath
        mainClass.set("util.PatchListGeneratorKt")
    }

    // Used by gradle-semantic-release-plugin.
    publish {
        dependsOn("generatePatchesList")
    }
}

// Use the published configuration from our standalone release only at build time.
// The installed patch needs no network lookup or companion bundle.
val generateTransitConfig = tasks.register("generateTransitConfig") {
    val output = layout.buildDirectory.dir("generated/transitConfig")
    val mapsBundle = "https://raw.githubusercontent.com/xiliav/bens-morphe-patches/" +
        "3a9d41e91e4bda027f1e9efc5d7b5d446ca4d857/Transit-Maps-1.0.0.mpp"
    val digest = "ceb7cba0c47f47b12f32b96775a79acf6d503feb5ea08a4783db2db01fbec8dd"
    inputs.property("mapsBundleSha256", digest)
    outputs.dir(output)
    doLast {
        val bundle = temporaryDir.resolve("maps.jar")
        URI(mapsBundle).toURL().openStream().use { stream ->
            bundle.outputStream().use { stream.copyTo(it) }
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(bundle.readBytes())
        check(hash.joinToString("") { "%02x".format(it) } == digest) { "Unexpected Maps bundle" }
        val key = URLClassLoader(arrayOf(bundle.toURI().toURL()), null).use { loader ->
            loader.loadClass("app.xiliav.transitmaps.KeyKt").getMethod("privateMapsKey").invoke(null) as String
        }
        check(key.matches(Regex("AIza[A-Za-z0-9_-]{35}"))) { "Invalid Maps configuration" }
        output.get().file("TransitConfig.kt").asFile.writeText(
            "package app.template.patches.thetransit\n\ninternal const val bundledTransitMapsKey = \"$key\"\n"
        )
    }
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir(generateTransitConfig)
}
