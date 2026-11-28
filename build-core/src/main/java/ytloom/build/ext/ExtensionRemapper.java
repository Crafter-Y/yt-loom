package ytloom.build.ext;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import ytloom.build.mappings.VersionMappings;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Remaps the extension's classes from named to one version's official names.
 *
 * <p>Only what our classes reference is resolved: classes through the mappings, members by walking the owner's named
 * hierarchy (our classes, then the named jar) up to the first class whose mappings name the member. tiny-remapper
 * propagates names over the whole compile version's hierarchy and fails wherever it changed between versions, also
 * in classes the extension never touches: a class of 20.21.37 implements two interfaces whose methods 20.40.45, which
 * dropped that class, gives one name.
 */
public final class ExtensionRemapper {
	private ExtensionRemapper() {
	}

	/**
	 * @param namedJar   compile version's named jar, for inheritance
	 * @param androidJar platform classes; members of platform classes keep their names, so it is not read
	 */
	public static Map<String, byte[]> remap(Map<String, byte[]> namedClasses, VersionMappings mappings, Path namedJar, Path androidJar) {
		try (Hierarchy hierarchy = new Hierarchy(namedClasses, namedJar)) {
			Remapper remapper = new Remapper(Opcodes.ASM9) {
				@Override
				public String map(String internalName) {
					return mappings.knowsNamedClass(internalName) ? mappings.toOfficialClass(internalName) : internalName;
				}

				@Override
				public String mapMethodName(String owner, String name, String descriptor) {
					if (name.startsWith("<") || owner.startsWith("[") || name.startsWith(FieldNames.PREFIX)) return name;
					return member(owner, name, descriptor, true);
				}

				/** A lambda or method reference implements its interface's method: that name must be the version's too. */
				@Override
				public String mapInvokeDynamicMethodName(String name, String descriptor, Handle bootstrap, Object... arguments) {
					if (!isLambdaMetafactory(bootstrap) || arguments.length == 0 || !(arguments[0] instanceof Type sam)) return name;
					return member(Type.getReturnType(descriptor).getInternalName(), name, sam.getDescriptor(), true);
				}

				@Override
				public String mapFieldName(String owner, String name, String descriptor) {
					if (name.startsWith(FieldNames.PREFIX)) return name;
					return member(owner, name, descriptor, false);
				}

				private String member(String owner, String name, String descriptor, boolean method) {
					for (String cls : hierarchy.ancestors(owner)) {
						if (!mappings.knowsNamedClass(cls)) continue;
						Optional<String> mapped = method ? mappings.officialMethodName(cls, name, descriptor)
								: mappings.officialFieldName(cls, name, descriptor);
						if (mapped.isPresent()) return mapped.get();
					}
					return name;
				}
			};
			Map<String, byte[]> out = new TreeMap<>();
			namedClasses.forEach((name, bytes) -> {
				ClassWriter writer = new ClassWriter(0);
				new ClassReader(bytes).accept(new ClassRemapper(writer, remapper), 0);
				out.put(remapper.map(name), writer.toByteArray());
			});
			return out;
		}
	}

	static boolean isLambdaMetafactory(Handle bootstrap) {
		return bootstrap.getOwner().equals("java/lang/invoke/LambdaMetafactory");
	}

	/** Superclasses and interfaces in named space, read lazily from our classes and the named jar. */
	private static final class Hierarchy implements AutoCloseable {
		private final Map<String, byte[]> ours;
		private final ZipFile jar;
		private final Map<String, List<String>> parents = new HashMap<>();

		Hierarchy(Map<String, byte[]> ours, Path namedJar) {
			this.ours = ours;
			try {
				this.jar = new ZipFile(namedJar.toFile());
			} catch (IOException e) {
				throw new UncheckedIOException("Could not open " + namedJar, e);
			}
		}

		/** {@code cls} first, then its ancestors breadth-first. */
		List<String> ancestors(String cls) {
			List<String> order = new ArrayList<>();
			Deque<String> queue = new ArrayDeque<>(List.of(cls));
			Set<String> seen = new HashSet<>();
			while (!queue.isEmpty()) {
				String current = queue.poll();
				if (!seen.add(current)) continue;
				order.add(current);
				queue.addAll(parents(current));
			}
			return order;
		}

		private List<String> parents(String cls) {
			return parents.computeIfAbsent(cls, name -> {
				byte[] bytes = ours.get(name);
				if (bytes == null) bytes = fromJar(name);
				if (bytes == null) return List.of();
				ClassReader reader = new ClassReader(bytes);
				List<String> list = new ArrayList<>();
				if (reader.getSuperName() != null) list.add(reader.getSuperName());
				list.addAll(List.of(reader.getInterfaces()));
				return list;
			});
		}

		private byte[] fromJar(String name) {
			ZipEntry entry = jar.getEntry(name + ".class");
			if (entry == null) return null;
			try (InputStream in = jar.getInputStream(entry)) {
				return in.readAllBytes();
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}

		@Override
		public void close() {
			try {
				jar.close();
			} catch (IOException ignored) {
				// read-only
			}
		}
	}
}
