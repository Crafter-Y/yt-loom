package ytloom.build.mappings;

import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.adapter.MappingSourceNsSwitch;
import net.fabricmc.mappingio.tree.MappingTree;
import net.fabricmc.mappingio.tree.MemoryMappingTree;
import net.fabricmc.tinyremapper.IMappingProvider;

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
		MemoryMappingTree tree = new MemoryMappingTree();
		try {
			MappingReader.read(snapshot, new MappingSourceNsSwitch(tree, "intermediary"));
			MappingReader.read(namedV2, tree);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not read the mappings of " + version, e);
		}
		int named = tree.getNamespaceId("named");
		for (MappingTree.ClassMapping cls : tree.getClasses()) {
			if (cls.getDstName(named) == null) cls.setDstName(cls.getSrcName(), named);
			for (MappingTree.MethodMapping m : cls.getMethods()) {
				if (m.getDstName(named) == null) m.setDstName(m.getSrcName(), named);
			}
			for (MappingTree.FieldMapping f : cls.getFields()) {
				if (f.getDstName(named) == null) f.setDstName(f.getSrcName(), named);
			}
		}
		tree.setIndexByDstNames(true);
		return new VersionMappings(version, tree);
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

	/** Whether V's official class exists for this named class. */
	public boolean hasOfficialClass(String namedClass) {
		MappingTree.ClassMapping cls = tree.getClass(namedClass, named);
		return cls != null && cls.getDstName(official) != null;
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

	/** named → V official, for tiny-remapper. Only entries that exist in V. */
	public IMappingProvider remapperMappings() {
		return acceptor -> {
			for (MappingTree.ClassMapping cls : tree.getClasses()) {
				String namedOwner = cls.getDstName(named);
				if (cls.getDstName(official) == null) continue;
				acceptor.acceptClass(namedOwner, cls.getDstName(official));
				for (MappingTree.MethodMapping m : cls.getMethods()) {
					if (m.getDstName(official) == null || m.getDesc(named) == null) continue;
					acceptor.acceptMethod(new IMappingProvider.Member(namedOwner, m.getDstName(named), m.getDesc(named)),
							m.getDstName(official));
				}
				for (MappingTree.FieldMapping f : cls.getFields()) {
					if (f.getDstName(official) == null || f.getDesc(named) == null) continue;
					acceptor.acceptField(new IMappingProvider.Member(namedOwner, f.getDstName(named), f.getDesc(named)),
							f.getDstName(official));
				}
			}
		};
	}
}
