package ytloom.build.mappings;

import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.MappingWriter;
import net.fabricmc.mappingio.adapter.MappingSourceNsSwitch;
import net.fabricmc.mappingio.format.MappingFormat;
import net.fabricmc.mappingio.tree.MappingTree;
import net.fabricmc.mappingio.tree.MemoryMappingTree;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Names of one YouTube version V: the compile version's named names (Tiny v2 {@code intermediary named}) joined
 * through intermediary IDs with V's snapshot (Tiny v1 {@code official intermediary}). Entries without a named name
 * use their intermediary ID as named name.
 */
public final class VersionMappings {
	private final String version;
	private final MemoryMappingTree tree;
	private final int official;
	private final int named;

	private VersionMappings(String version, MemoryMappingTree tree) {
		this.version = version;
		this.tree = tree;
		this.official = tree.getNamespaceId("official");
		this.named = tree.getNamespaceId("named");
	}

	public static VersionMappings load(String version, Path namedV2, Path snapshot) {
		MemoryMappingTree tree;
		try {
			tree = join(namedV2, snapshot);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read the mappings of " + version, e);
		}
		fillMissing(tree, "named");
		tree.setIndexByDstNames(true);
		return new VersionMappings(version, tree);
	}

	/** Writes Tiny v2 {@code official intermediary named} for the named jar; missing names are the intermediary one. */
	public static void writeMerged(Path namedV2, Path snapshot, Path out) throws IOException {
		MemoryMappingTree tree = join(namedV2, snapshot);
		fillMissing(tree, "official");
		fillMissing(tree, "named");
		try (MappingWriter writer = MappingWriter.create(out, MappingFormat.TINY_2_FILE)) {
			tree.accept(new MappingSourceNsSwitch(writer, "official"));
		}
	}

	/** Tree with source {@code intermediary}: the snapshot's official names plus the named names. */
	private static MemoryMappingTree join(Path namedV2, Path snapshot) throws IOException {
		MemoryMappingTree tree = new MemoryMappingTree();
		MappingReader.read(snapshot, new MappingSourceNsSwitch(tree, "intermediary"));
		MappingReader.read(namedV2, tree);
		return tree;
	}

	private static void fillMissing(MemoryMappingTree tree, String namespace) {
		int ns = tree.getNamespaceId(namespace);
		for (MappingTree.ClassMapping cls : tree.getClasses()) {
			if (cls.getDstName(ns) == null) cls.setDstName(cls.getSrcName(), ns);
			for (MappingTree.MethodMapping m : cls.getMethods()) {
				if (m.getDstName(ns) == null) m.setDstName(m.getSrcName(), ns);
			}
			for (MappingTree.FieldMapping f : cls.getFields()) {
				if (f.getDstName(ns) == null) f.setDstName(f.getSrcName(), ns);
			}
		}
	}

	public String version() {
		return version;
	}

	/** V's official name of a named class; unmapped (or absent in V) names come back unchanged. */
	public String toOfficialClass(String namedClass) {
		MappingTree.ClassMapping cls = tree.getClass(namedClass, named);
		String name = cls == null ? null : cls.getDstName(official);
		return name != null ? name : namedClass;
	}

	public String toNamedClass(String officialClass) {
		MappingTree.ClassMapping cls = tree.getClass(officialClass, official);
		String name = cls == null ? null : cls.getDstName(named);
		return name != null ? name : officialClass;
	}

	public Optional<String> officialClassByIntermediary(String id) {
		MappingTree.ClassMapping cls = tree.getClass(id);
		return Optional.ofNullable(cls == null ? null : cls.getDstName(official));
	}

	/** Whether the mappings name this class at all (in any version: the compile version's names). */
	public boolean knowsNamedClass(String namedClass) {
		return tree.getClass(namedClass, named) != null;
	}

	/** Named name of V's official method; unmapped → the official name. */
	public String namedMethodName(String officialOwner, String officialName, String officialDesc) {
		MappingTree.MethodMapping m = tree.getMethod(officialOwner, officialName, officialDesc, official);
		String name = m == null ? null : m.getDstName(named);
		return name != null ? name : officialName;
	}

	/** Named name of V's official field; unmapped → the official name. */
	public String namedFieldName(String officialOwner, String officialName, String officialDesc) {
		MappingTree.FieldMapping f = tree.getField(officialOwner, officialName, officialDesc, official);
		String name = f == null ? null : f.getDstName(named);
		return name != null ? name : officialName;
	}

	/** V's official name of a method declared on {@code namedOwner}, if the mappings have one. */
	public Optional<String> officialMethodName(String namedOwner, String namedName, String namedDesc) {
		MappingTree.MethodMapping m = tree.getMethod(namedOwner, namedName, namedDesc, named);
		return Optional.ofNullable(m == null ? null : m.getDstName(official));
	}

	/** V's official name of a field declared on {@code namedOwner}, if the mappings have one. */
	public Optional<String> officialFieldName(String namedOwner, String namedName, String namedDesc) {
		MappingTree.FieldMapping f = tree.getField(namedOwner, namedName, namedDesc, named);
		return Optional.ofNullable(f == null ? null : f.getDstName(official));
	}

	public String namedDesc(String officialDesc) {
		return tree.mapDesc(officialDesc, official, named);
	}

	public String officialDesc(String namedDesc) {
		return tree.mapDesc(namedDesc, named, official);
	}
}
