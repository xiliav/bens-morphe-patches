import java.net.URI
import java.net.URLClassLoader
import java.security.MessageDigest

// Use the published configuration from our standalone release only at build time.
// The installed patch needs no network lookup or companion bundle.
tasks.register("generateTransitConfig") {
    val output = layout.buildDirectory.dir("generated/transitConfig")
    val commit = "3a9d41e91e4bda027f1e9efc5d7b5d446ca4d857"
    val name = "Transit-Maps-1.0.0.mpp"
    val offline = gradle.startParameter.isOffline
    val checkout = rootProject.projectDir
    val localBundle = providers.exec {
        workingDir(checkout)
        commandLine("git", "cat-file", "blob", "$commit:$name")
        isIgnoreExitValue = true
    }
    val digest = "ceb7cba0c47f47b12f32b96775a79acf6d503feb5ea08a4783db2db01fbec8dd"
    inputs.property("mapsBundleSha256", digest)
    outputs.dir(output)
    doLast {
        val bundle = temporaryDir.resolve("maps.jar")
        // Full checkouts contain the pinned object via the transit-maps-bundle-1.0.0 tag.
        if (localBundle.result.get().exitValue == 0) {
            bundle.writeBytes(localBundle.standardOutput.asBytes.get())
        } else {
            check(!offline) { "Fetch tag transit-maps-bundle-1.0.0 before building Transit offline" }
            val url = "https://raw.githubusercontent.com/xiliav/bens-morphe-patches/$commit/$name"
            URI(url).toURL().openConnection().apply {
                connectTimeout = 15_000
                readTimeout = 30_000
            }.getInputStream().use { stream ->
                bundle.outputStream().use { stream.copyTo(it) }
            }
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
