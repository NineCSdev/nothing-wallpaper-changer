package com.ninecsdev.wallpaperchanger

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fails when a source file crosses a package boundary the app relies on.
 *
 * Each rule reads imports or calls straight from the sources, so a file that compiles but sits on
 * the wrong side of a boundary is caught here. Every failure names the supported way.
 */
class ArchitectureRulesTest {

    private val root = File("src/main/java/com/ninecsdev/wallpaperchanger")
    private val pkg = "com.ninecsdev.wallpaperchanger"

    private class Source(val path: String, val lines: List<String>) {
        val imports = lines.filter { it.startsWith("import ") }.map { it.removePrefix("import ").trim() }
    }

    private val sources: List<Source> by lazy {
        check(root.isDirectory) { "Sources not found at ${root.absolutePath}; run from the app module" }
        root.walkTopDown().filter { it.extension == "kt" }
            .map { Source(it.relativeTo(root).invariantSeparatorsPath, it.readLines()) }
            .toList()
    }

    private val sharedUi = setOf("components", "designsystem", "gestures", "thumbnails", "theme")

    /** Top-level `ui/` packages that are screens: everything that is neither shared UI nor the nav graph. */
    private val screens: Set<String> by lazy {
        File(root, "ui").listFiles { f -> f.isDirectory }!!.map { it.name }.toSet() - sharedUi - "navigation"
    }

    private fun Source.screenImports() = imports.filter { import ->
        screens.any { import.startsWith("$pkg.ui.$it.") }
    }

    private fun assertNone(violations: List<String>, fix: String) =
        assertTrue("${violations.size} violation(s):\n  ${violations.joinToString("\n  ")}\n$fix", violations.isEmpty())

    private fun importViolations(inDir: String, allowed: Set<String> = emptySet(), banned: (String) -> Boolean) =
        sources.filter { it.path.startsWith(inDir) }.flatMap { source ->
            source.imports.filter(banned).map { "${source.path} imports $it" }
        }.filterNot { it in allowed }

    @Test
    fun `model holds no Android type`() = assertNone(
        importViolations("model/") { it.startsWith("android.") },
        "model/ may import androidx.room and nothing else from the platform. Pass what you need in " +
            "(a `(Int) -> String` for a string resource, like resolveDisplayName) or move the function to its caller's layer."
    )

    @Test
    fun `model and util stay below every other layer`() = assertNone(
        importViolations("model/") { import -> listOf("data", "logic", "service", "ui").any { import.startsWith("$pkg.$it.") } } +
            importViolations("util/") { import -> listOf("model", "data", "logic", "service", "ui").any { import.startsWith("$pkg.$it.") } },
        "model/ and util/ are imported by everything, so they import no other app layer. Domain logic goes in logic/<subsystem>/."
    )

    @Test
    fun `data reaches logic only through ServiceLifecycle`() = assertNone(
        importViolations("data/", allowed = emptySet()) { import ->
            (import.startsWith("$pkg.logic.") && import != "$pkg.logic.lifecycle.ServiceLifecycle") ||
                import.startsWith("$pkg.service.") || import.startsWith("$pkg.ui.")
        },
        "data/ may import logic.lifecycle.ServiceLifecycle and nothing else above it. Have the logic/ caller pass the value in, or expose a Flow for logic/ to collect."
    )

    @Test
    fun `logic does not import the service or the UI`() = assertNone(
        importViolations(
            "logic/",
            // The two edges that existed when this rule was written. Shrink this set, never grow it.
            allowed = setOf(
                "logic/atmosphere/WallpaperModeResolver.kt imports $pkg.service.atmosphere.AtmosphereWallpaperService",
                "logic/lifecycle/ServiceLifecycle.kt imports $pkg.service.RotationService",
            )
        ) { it.startsWith("$pkg.service.") || it.startsWith("$pkg.ui.") },
        "logic/ is called by service/ and ui/, never the reverse. What both sides of the engine need goes in logic/atmosphere/protocol/; starting or stopping the service goes through ServiceLifecycle."
    )

    @Test
    fun `the design system knows nothing about the domain`() = assertNone(
        importViolations("ui/designsystem/") { import -> listOf("model", "data", "logic", "service").any { import.startsWith("$pkg.$it.") } },
        "ui/designsystem/ takes plain values (String, Int, Boolean, lambdas). A widget that needs a domain type belongs in ui/components/."
    )

    @Test
    fun `a screen never imports another screen`() = assertNone(
        sources.flatMap { source ->
            val own = screens.firstOrNull { source.path.startsWith("ui/$it/") } ?: return@flatMap emptyList()
            source.screenImports().filterNot { it.startsWith("$pkg.ui.$own.") }.map { "${source.path} imports $it" }
        },
        "Move what two screens share into ui/components/ (domain widgets), ui/designsystem/ (primitives), ui/gestures/ or ui/thumbnails/."
    )

    @Test
    fun `shared UI never imports a screen`() = assertNone(
        sources.filter { source -> sharedUi.any { source.path.startsWith("ui/$it/") } }
            .flatMap { source -> source.screenImports().map { "${source.path} imports $it" } },
        "Shared UI is imported by screens, never the reverse. Hoist the screen-specific part into a parameter or a slot lambda."
    )

    @Test
    fun `only the delivery files write the system wallpaper`() {
        // Shrink this set, never grow it: a new write belongs in one of these files, not a new one.
        val writers = setOf(
            "logic/delivery/WallpaperDelivery.kt",
            "logic/atmosphere/AtmosphereExit.kt",
            "logic/atmosphere/AtmosphereTransition.kt",
        )
        val write = Regex("""\.(setBitmap|setStream|setResource|clearWallpaper|clear)\(""")
        assertNone(
            sources.filter { it.path !in writers && "android.app.WallpaperManager" in it.imports }.flatMap { source ->
                source.lines.withIndex().filter { write.containsMatchIn(it.value) }
                    .map { "${source.path}:${it.index + 1} ${it.value.trim()}" }
            },
            "Apply a wallpaper through WallpaperDelivery (applyWallpaper, applyBufferWallpaper, applyDefaultWallpaper): " +
                "it resolves the effective mode and records what was applied. A raw WallpaperManager write skips both."
        )
    }
}
