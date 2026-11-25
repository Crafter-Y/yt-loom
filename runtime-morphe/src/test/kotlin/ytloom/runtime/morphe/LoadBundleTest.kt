package ytloom.runtime.morphe

import app.morphe.patcher.patch.loadPatchesFromJar
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.writer.io.FileDataStore
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.ResourcePatch
import ytloom.api.CallbackInfo
import ytloom.build.LoomBuildInput
import ytloom.build.LoomDataBuilder
import ytloom.build.bundle.BackendSpec
import ytloom.build.bundle.BundleInfo
import ytloom.build.bundle.BundleWriter
import ytloom.build.ext.ProjectPrefix
import ytloom.build.res.Aapt2
import ytloom.runtime.LoomPatchRuntime
import ytloom.runtime.data.InjectEntry
import ytloom.runtime.dex.EntryInjector
import ytloom.testing.FixtureWorld
import ytloom.testing.InMemoryCompiler
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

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

        /** Builds a Morphe bundle of the fixture mixin (plus [extra] sources and [res] files) for the given prefix. */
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
            val out = dir.resolve("bundle.mpp")
            BundleWriter.write(
                BackendSpec.MORPHE, prefix, data,
                listOf(location(LoomPatchRuntime::class.java), location(LoomMorphe::class.java)), api,
                BundleInfo("test", "", "1.0", "", "", "", "", "GPL-3.0-only", "1.14.0"), out,
            )
            return out.toFile()
        }
    }

    @Test
    fun loadsNamedPatch() {
        val patch = loadPatchesFromJar(setOf(bundle(ProjectPrefix.of("com.example", "test")))).single()
        assertEquals("Hide ads", patch.name)
        assertEquals("Hides ads", patch.description)
        assertTrue(patch.dependencies.any { it.name == null }, "depends on the hidden core patch")
        val compatibility = patch.compatibility!!.single()
        assertEquals("com.google.android.youtube", compatibility.packageName)
        assertEquals(listOf("1.0.0", "1.1.0"), compatibility.targets.map { it.version })
    }

    @Test
    fun twoBundlesLoadWithSeparateCorePatches() {
        val a = bundle(ProjectPrefix("a", "ytloom/p/a"))
        val b = bundle(ProjectPrefix("b", "ytloom/p/b"))
        val loaded = loadPatchesFromJar(setOf(a, b))
        assertEquals(2, loaded.size)
        val coreA = loaded.byPatchesFile.getValue(a).single().dependencies.single { it.name == null }
        val coreB = loaded.byPatchesFile.getValue(b).single().dependencies.single { it.name == null }
        assertNotSame(coreA, coreB)
    }

    @Test
    fun extensionReadsWithMorpheDexlib() {
        val prefix = ProjectPrefix.of("com.example", "read")
        val loader = URLClassLoader(arrayOf(bundle(prefix).toURI().toURL()), null)
        val types = LoomPatchRuntime(loader, prefix.id()).extensionClasses("1.1.0").map { it.type }
        assertTrue("Lcom/example/test/HideAdsMixin\$LoomBridge;" in types, types.toString())
    }

    @Test
    fun entryInjectionWithMorpheDexlib() {
        // Only Morphe's dexlib2 fork is on this test classpath (see build.gradle).
        assertTrue(
            DexBackedDexFile::class.java.protectionDomain.codeSource.location.toString().contains("MorpheApp"),
            DexBackedDexFile::class.java.protectionDomain.codeSource.location.toString(),
        )
        val dex = ZipFile(world.apks().getValue("1.0.0").toFile()).use { it.getInputStream(it.getEntry("classes.dex")).readAllBytes() }
        val player = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), ByteArrayInputStream(dex)).classes.single { it.type == "La;" }
        val play = player.methods.single { it.name == "a" && it.parameterTypes.map(CharSequence::toString) == listOf("Lb;") }
        val inject = InjectEntry(
            "p", "La;", "a", "(Lb;)V", false, true, "Lt/M\$LoomBridge;", "inject\$0",
            "(La;Lb;)Lytloom/p/p/api/CallbackInfo;", "Lytloom/p/p/api/CallbackInfo;",
        )
        val injected = EntryInjector.inject(play, inject)

        val pool = DexPool(Opcodes.forApi(26))
        pool.internClass(ImmutableClassDef(player.type, player.accessFlags, player.superclass, player.interfaces, null, null,
            player.fields, player.methods.map { if (it.name == "a" && it.parameterTypes.size == 1) injected else ImmutableMethod.of(it) }))
        val file = Files.createTempFile(Files.createDirectories(Path.of("build/load-bundle-test")), "morphe", ".dex")
        pool.writeTo(FileDataStore(file.toFile()))

        val reread = DexBackedDexFile.fromInputStream(Opcodes.forApi(26), ByteArrayInputStream(Files.readAllBytes(file))).classes.single()
            .methods.single { it.name == "a" && it.parameterTypes.size == 1 }
        val first = reread.implementation!!.instructions.first()
        assertEquals(Opcode.INVOKE_STATIC_RANGE, first.opcode)
        assertEquals("inject\$0", ((first as Instruction3rc).reference as MethodReference).name)
    }

    private fun closure(patch: Patch): Set<Patch> = setOf(patch) + patch.dependencies.flatMap { closure(it) }

    private fun resourcePatches(patch: Patch) = closure(patch).filter { it is ResourcePatch }

    private fun load(bundle: File) = loadPatchesFromJar(setOf(bundle)).single()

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
        assertTrue(resources.single().dependencies.any { it.name == null && it !is ResourcePatch }, "after the core patches")
    }

    @Test
    fun registersOptionsOnTheirPatch() {
        val options = "package com.example.test;\npublic class Opts {\n" +
            "\t@ytloom.api.Option(key = \"packageName\", title = \"Package name\", description = \"d\", required = true)\n" +
            "\tpublic static String pkg = \"app.loom\";\n" +
            "\t@ytloom.api.Option public static int count = 3;\n}\n"
        val patch = loadPatchesFromJar(setOf(bundle(ProjectPrefix.of("com.example", "options"), mapOf("com.example.test.Opts" to options)))).single()
        val pkg = patch.options["packageName"]!!
        assertEquals("app.loom", pkg.default)
        assertEquals("d", pkg.description)
        assertTrue(pkg.required)
        assertEquals(3, patch.options["count"]!!.default)
    }
}
