package ytloom.runtime.revanced

import app.revanced.patcher.patch.loadPatches
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ytloom.api.CallbackInfo
import ytloom.build.LoomBuildInput
import ytloom.build.LoomDataBuilder
import ytloom.build.bundle.BackendSpec
import ytloom.build.bundle.BundleInfo
import ytloom.build.bundle.BundleWriter
import ytloom.build.ext.ProjectPrefix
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

        /** Builds a ReVanced bundle of the fixture mixin for the given prefix. */
        fun bundle(prefix: ProjectPrefix): File {
            val dir = Files.createTempDirectory(Files.createDirectories(Path.of("build/load-bundle-test")), prefix.id())
            val api = location(CallbackInfo::class.java)
            val classes = dir.resolve("classes")
            InMemoryCompiler.compile(mapOf("com.example.test.HideAdsMixin" to MIXIN), listOf(api, world.namedJar()))
                .forEach { (name, bytes) ->
                    val file = classes.resolve("$name.class")
                    Files.createDirectories(file.parent)
                    Files.write(file, bytes)
                }
            val data = dir.resolve("data")
            LoomDataBuilder.build(
                LoomBuildInput(
                    prefix, "Hide ads", "Hides ads", world.versions(), FixtureWorld.COMPILE_VERSION, listOf(classes),
                    listOf(), api, world.namedJar(), null, world.namedV2(), world.snapshots(), world.apks(), null, "", null, null,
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
    fun twoBundlesLoadTogether() {
        val a = bundle(ProjectPrefix("a", "ytloom/p/a"))
        val b = bundle(ProjectPrefix("b", "ytloom/p/b"))
        val patches = loadPatches(a, b) { file, e -> throw AssertionError(file.toString(), e) }
        assertEquals(2, patches.size)
        val byFile = patches.patchesByFile
        val coreA = byFile.getValue(a).single().dependencies.single { it.name == null }
        val coreB = byFile.getValue(b).single().dependencies.single { it.name == null }
        assertNotNull(coreA)
        assertNotSame(coreA, coreB)
    }
}
