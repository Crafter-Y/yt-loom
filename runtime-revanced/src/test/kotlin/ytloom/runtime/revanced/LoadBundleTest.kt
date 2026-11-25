package ytloom.runtime.revanced

import app.revanced.patcher.patch.loadPatches
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import app.revanced.patcher.patch.Patch
import ytloom.api.CallbackInfo
import ytloom.build.LoomBuildInput
import ytloom.build.LoomDataBuilder
import ytloom.build.bundle.BackendSpec
import ytloom.build.bundle.BundleInfo
import ytloom.build.bundle.BundleWriter
import ytloom.build.ext.ProjectPrefix
import ytloom.build.res.Aapt2
import ytloom.runtime.LoomPatchRuntime
import ytloom.testing.FixtureWorld
import ytloom.testing.InMemoryCompiler
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class LoadBundleTest {
    companion object {
        val world: FixtureWorld = FixtureWorld.create(Path.of("build/fixture-world"))

        fun location(cls: Class<*>): Path = Path.of(cls.protectionDomain.codeSource.location.toURI())

        const val MIXIN = "package com.example.test;\nimport ytloom.api.*;\nimport com.example.*;\n" +
            "@Mixin(Player.class)\npublic class HideAdsMixin {\n\tpublic HideAdsMixin(Player p) {}\n" +
            "\t@Inject(method = \"play\", at = @At(\"HEAD\"), cancellable = true) void onPlay(Video v, CallbackInfo ci) {}\n}\n"

        const val TRANSFORM = "package com.example.test;\nimport ytloom.api.res.*;\n" +
            "@ResourceTransform\npublic class Rename implements ResourceTransformer {\n" +
            "\tpublic void apply(ResourceContext res) { res.strings(\"values\").set(\"app_name\", \"Loom\"); }\n}\n"

        /** Builds a ReVanced bundle of the fixture mixin (plus [extra] sources and [res] files) for the given prefix. */
        fun bundle(prefix: ProjectPrefix, extra: Map<String, String> = mapOf(), res: Map<String, String> = mapOf()): File {
            val dir = Files.createTempDirectory(Files.createDirectories(Path.of("build/load-bundle-test")), prefix.id())
            val api = location(CallbackInfo::class.java)
            val classes = dir.resolve("classes")
            InMemoryCompiler.compile(mapOf("com.example.test.HideAdsMixin" to MIXIN) + extra, listOf(api, world.namedJar()))
                .forEach { (name, bytes) ->
                    val file = classes.resolve("$name.class")
                    Files.createDirectories(file.parent)
                    Files.write(file, bytes)
                }
            val resDir = dir.resolve("res")
            res.forEach { (path, text) ->
                Files.createDirectories(resDir.resolve(path).parent)
                Files.writeString(resDir.resolve(path), text)
            }
            if (res.isNotEmpty()) assumeTrue(world.androidJar() != null, "No Android SDK with platform 35 and build-tools found")
            val aapt2 = if (res.isEmpty()) null else Aapt2.locate(world.androidJar())
            val data = dir.resolve("data")
            LoomDataBuilder.build(
                LoomBuildInput(
                    prefix, "Hide ads", "Hides ads", world.versions(), FixtureWorld.COMPILE_VERSION, listOf(classes),
                    listOf(), api, world.namedJar(), null, world.namedV2(), world.snapshots(), world.apks(), world.apkMd5(), resDir, "test_", aapt2, dir.resolve("res-cache"),
                ),
                data,
            )
            val out = dir.resolve("bundle.rvp")
            BundleWriter.write(
                BackendSpec.REVANCED, prefix, data,
                listOf(location(LoomPatchRuntime::class.java), location(LoomRevanced::class.java)), api,
                BundleInfo("test", "", "1.0", "", "", "", "", "GPL-3.0-only", "22.0.1"), out,
            )
            return out.toFile()
        }
    }

    @Test
    fun loadsNamedPatch() {
        val patches = loadPatches(bundle(ProjectPrefix.of("com.example", "test"))) { file, e -> throw AssertionError(file.toString(), e) }
        val patch = patches.single()
        assertEquals("Hide ads", patch.name)
        assertEquals("Hides ads", patch.description)
        assertTrue(patch.dependencies.any { it.name == null }, "depends on the hidden core patch")
        assertEquals(setOf("com.google.android.youtube" to setOf("1.0.0", "1.1.0")), patch.compatiblePackages)
        val core = patch.dependencies.single { it.name == null }
        assertEquals(setOf("com.google.android.youtube" to setOf("1.0.0", "1.1.0")), core.compatiblePackages)
    }

    @Test
    fun twoBundlesLoadWithSeparateCorePatches() {
        val a = bundle(ProjectPrefix("a", "ytloom/p/a"))
        val b = bundle(ProjectPrefix("b", "ytloom/p/b"))
        val patches = loadPatches(a, b) { file, e -> throw AssertionError(file.toString(), e) }
        assertEquals(2, patches.size)
        val byFile = patches.patchesByFile
        val coreA = byFile.getValue(a).single().dependencies.single { it.name == null }
        val coreB = byFile.getValue(b).single().dependencies.single { it.name == null }
        assertNotSame(coreA, coreB)
    }

    private fun closure(patch: Patch): Set<Patch> = setOf(patch) + patch.dependencies.flatMap { closure(it) }

    /** The patcher's internal patch type (BYTECODE, RESOURCE, RAW_RESOURCE). */
    private fun type(patch: Patch): String =
        Patch::class.java.getDeclaredField("type").apply { isAccessible = true }.get(patch).toString()

    private fun resourcePatches(patch: Patch) = closure(patch).filter { type(it) == "RESOURCE" }

    private fun load(bundle: File) = loadPatches(bundle) { file, e -> throw AssertionError(file.toString(), e) }.single()

    @Test
    fun resourcePatchesOnlyWhenNeeded() {
        val patch = load(bundle(ProjectPrefix.of("com.example", "plain")))

        assertEquals(listOf<Patch>(), resourcePatches(patch))
    }

    @Test
    fun resourceCoreWhenResPresent() {
        val patch = load(bundle(ProjectPrefix.of("com.example", "res"),
            res = mapOf("values/strings.xml" to "<resources><string name=\"test_hello\">Hi</string></resources>")))

        val resources = resourcePatches(patch)
        assertEquals(1, resources.size)
        assertTrue(resources.single() in patch.dependencies)
    }

    @Test
    fun companionForTransforms() {
        val patch = load(bundle(ProjectPrefix.of("com.example", "transform"), extra = mapOf("com.example.test.Rename" to TRANSFORM)))

        val resources = resourcePatches(patch)
        assertEquals(1, resources.size)
        assertTrue(resources.single() in patch.dependencies)
        assertTrue(resources.single().dependencies.any { it.name == null && type(it) == "BYTECODE" }, "after the core patch")
    }

    @Test
    fun registersOptionsOnTheirPatch() {
        val options = "package com.example.test;\npublic class Opts {\n" +
            "\t@ytloom.api.Option(key = \"packageName\", title = \"Package name\", description = \"d\", required = true)\n" +
            "\tpublic static String pkg = \"app.loom\";\n" +
            "\t@ytloom.api.Option public static int count = 3;\n}\n"
        val bundle = bundle(ProjectPrefix.of("com.example", "options"), mapOf("com.example.test.Opts" to options))
        val patch = loadPatches(bundle) { file, e -> throw AssertionError(file.toString(), e) }.single()
        // ReVanced keys options by name, which is the title.
        val pkg = patch.options["Package name"]!!
        assertEquals("app.loom", pkg.default)
        assertEquals("d", pkg.description)
        assertTrue(pkg.required)
        assertEquals(3, patch.options["count"]!!.default)
    }
}
