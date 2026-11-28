package ytloom.runtime.data;

import ytloom.runtime.sites.AtEntry;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;

/**
 * Plain-text form of the bundle data: one record per line, tab-separated fields, the first field naming the record.
 * {@code \\}, {@code \t}, {@code \n} and {@code \r} are escaped; {@code \0} stands for null. Lists are written as a
 * count followed by the elements.
 */
public final class LoomDataCodec {
	private LoomDataCodec() {
	}

	public static String catalogPath(String prefixId) {
		return "loom/" + prefixId + "/catalog.txt";
	}

	public static String versionPath(String prefixId, String version) {
		return "loom/" + prefixId + "/" + version + "/version.txt";
	}

	public static String extensionDexPath(String prefixId, String version) {
		return "loom/" + prefixId + "/" + version + "/extension.dex";
	}

	/** Where a bundle's resources live, under their {@code res/...} path: {@code loom/<prefixId>/res/res/drawable/x.png}. */
	public static String resRoot(String prefixId) {
		return "loom/" + prefixId + "/res/";
	}

	public static String resourceIndexPath(String prefixId) {
		return "loom/" + prefixId + "/res.txt";
	}

	// Catalog: "catalog prefixId", "name projectName", "resources" (only when the bundle adds resources), "versions n v…",
	// "patch id name description n deps… m versions… k transforms…",
	// "option patchId key type owner field default title description required transformOwner" after its patch

	public static void writeCatalog(Catalog catalog, Writer out) throws IOException {
		List<String> versions = new ArrayList<>(List.of("versions"));
		addList(versions, catalog.versions());
		line(out, List.of("catalog", catalog.prefixId()));
		line(out, List.of("name", catalog.name()));
		if (catalog.hasResources()) line(out, List.of("resources"));
		line(out, versions);
		for (PatchEntry p : catalog.patches()) {
			List<String> fields = new ArrayList<>(List.of("patch", p.id()));
			fields.add(p.name());
			fields.add(p.description());
			addList(fields, p.dependsOn());
			addList(fields, p.versions());
			addList(fields, p.transforms());
			line(out, fields);
			for (OptionEntry o : p.options()) {
				line(out, nullable("option", p.id(), o.key(), o.type(), o.owner(), o.field(), OptionEntry.format(o.defaultValue()),
						o.title(), o.description(), flag(o.required()), o.transformOwner()));
			}
		}
		out.flush();
	}

	public static Catalog readCatalog(Reader in) throws IOException {
		String prefixId = null;
		List<String> versions = List.of();
		List<PatchEntry> patches = new ArrayList<>();
		boolean hasResources = false;
		String name = null;
		for (Record r : read(in)) {
			switch (r.kind()) {
				case "catalog":
					prefixId = r.next();
					break;
				case "name":
					name = r.next();
					break;
				case "resources":
					hasResources = true;
					break;
				case "versions":
					versions = r.list();
					break;
				case "patch":
					patches.add(new PatchEntry(r.next(), r.next(), r.next(), r.list(), r.list(), r.list()));
					break;
				case "option": {
					String patchId = r.next();
					String key = r.next();
					String type = r.next();
					OptionEntry option = new OptionEntry(key, type, r.next(), r.next(), OptionEntry.parse(type, r.next()), r.next(),
							r.next(), r.flag(), r.next());
					int last = patches.size() - 1;
					if (last < 0 || !patches.get(last).id().equals(patchId)) throw r.misplaced(patchId);
					PatchEntry p = patches.get(last);
					List<OptionEntry> options = new ArrayList<>(p.options());
					options.add(option);
					patches.set(last, new PatchEntry(p.id(), p.name(), p.description(), p.dependsOn(), p.versions(),
							p.transforms(), options));
					break;
				}
				default:
					throw r.unknown();
			}
		}
		if (prefixId == null) throw new IOException("catalog record missing");
		return new Catalog(prefixId, name != null ? name : prefixId, versions, patches, hasResources);
	}

	// Resource index: "file path" and "values path", paths starting with res/

	public static void writeResourceIndex(ResourceIndex index, Writer out) throws IOException {
		for (String file : index.files()) line(out, List.of("file", file));
		for (String values : index.values()) line(out, List.of("values", values));
		out.flush();
	}

	public static ResourceIndex readResourceIndex(Reader in) throws IOException {
		List<String> files = new ArrayList<>();
		List<String> values = new ArrayList<>();
		for (Record r : read(in)) {
			switch (r.kind()) {
				case "file":
					files.add(r.next());
					break;
				case "values":
					values.add(r.next());
					break;
				default:
					throw r.unknown();
			}
		}
		return new ResourceIndex(files, values);
	}

	// Version: "version v", "fingerprint sig", "access KIND owner name desc nonFinal", "field patchId owner name type static",
	// "inject patchId owner name desc static cancellable bridgeOwner bridgeName bridgeDesc callbackType kind at… argIndex ifOption expectedMatches n shares…",
	// at = "point target opcode constant ordinal shift" followed by sliceFrom and sliceTo, each an at or a single null;
	// "interface patchId owner iface"

	public static void writeVersion(VersionData data, Writer out) throws IOException {
		line(out, List.of("version", data.version()));
		for (String sig : data.fingerprint()) line(out, List.of("fingerprint", sig));
		for (AccessEntry a : data.access()) {
			line(out, nullable("access", a.kind().name(), a.owner(), a.name(), a.desc(), flag(a.nonFinal())));
		}
		for (FieldEntry f : data.fields()) {
			line(out, List.of("field", f.patchId(), f.owner(), f.name(), f.type(), flag(f.isStatic())));
		}
		for (InjectEntry i : data.injects()) {
			List<String> fields = nullable("inject", i.patchId(), i.owner(), i.name(), i.desc(), flag(i.isStatic()),
					flag(i.cancellable()), i.bridgeOwner(), i.bridgeName(), i.bridgeDesc(), i.callbackType(), i.kind());
			addAt(fields, i.at());
			fields.add(Integer.toString(i.argIndex()));
			fields.add(i.ifOption());
			fields.add(Integer.toString(i.expectedMatches()));
			addList(fields, i.shares());
			line(out, fields);
		}
		for (InterfaceEntry i : data.interfaces()) line(out, List.of("interface", i.patchId(), i.owner(), i.iface()));
		out.flush();
	}

	public static VersionData readVersion(Reader in) throws IOException {
		String version = null;
		List<String> fingerprint = new ArrayList<>();
		List<AccessEntry> access = new ArrayList<>();
		List<FieldEntry> fields = new ArrayList<>();
		List<InjectEntry> injects = new ArrayList<>();
		List<InterfaceEntry> interfaces = new ArrayList<>();
		for (Record r : read(in)) {
			switch (r.kind()) {
				case "version":
					version = r.next();
					break;
				case "fingerprint":
					fingerprint.add(r.next());
					break;
				case "access":
					access.add(new AccessEntry(r.kindValue(), r.next(), r.next(), r.next(), r.flag()));
					break;
				case "field":
					fields.add(new FieldEntry(r.next(), r.next(), r.next(), r.next(), r.flag()));
					break;
				case "inject":
					injects.add(new InjectEntry(r.next(), r.next(), r.next(), r.next(), r.flag(), r.flag(),
							r.next(), r.next(), r.next(), r.next(), r.next(), readAt(r), Integer.parseInt(r.next()), r.next(),
							Integer.parseInt(r.next()), r.list()));
					break;
				case "interface":
					interfaces.add(new InterfaceEntry(r.next(), r.next(), r.next()));
					break;
				default:
					throw r.unknown();
			}
		}
		if (version == null) throw new IOException("version record missing");
		return new VersionData(version, fingerprint, access, fields, injects, interfaces);
	}

	private static void addAt(List<String> fields, AtEntry at) {
		if (at == null) {
			fields.add(null);
			return;
		}
		fields.addAll(nullable(at.point().name(), at.target(), Integer.toString(at.opcode()), at.constant(),
				Integer.toString(at.ordinal()), at.shift().name()));
		addAt(fields, at.sliceFrom());
		addAt(fields, at.sliceTo());
	}

	private static AtEntry readAt(Record r) throws IOException {
		String point = r.next();
		if (point == null) return null;
		return new AtEntry(AtEntry.Point.valueOf(point), r.next(), Integer.parseInt(r.next()), r.next(), Integer.parseInt(r.next()),
				AtEntry.Shift.valueOf(r.next()), readAt(r), readAt(r));
	}

	private static List<String> nullable(String... fields) {
		List<String> list = new ArrayList<>();
		for (String f : fields) list.add(f);
		return list;
	}

	private static String flag(boolean value) {
		return value ? "1" : "0";
	}

	private static void addList(List<String> fields, List<String> values) {
		fields.add(Integer.toString(values.size()));
		fields.addAll(values);
	}

	private static void line(Writer out, List<String> fields) throws IOException {
		for (int i = 0; i < fields.size(); i++) {
			if (i > 0) out.write('\t');
			out.write(escape(fields.get(i)));
		}
		out.write('\n');
	}

	static String escape(String value) {
		if (value == null) return "\\0";
		StringBuilder out = new StringBuilder(value.length());
		for (char c : value.toCharArray()) {
			switch (c) {
				case '\\': out.append("\\\\"); break;
				case '\t': out.append("\\t"); break;
				case '\n': out.append("\\n"); break;
				case '\r': out.append("\\r"); break;
				default: out.append(c);
			}
		}
		return out.toString();
	}

	static String unescape(String value, int line) throws IOException {
		if (value.equals("\\0")) return null;
		StringBuilder out = new StringBuilder(value.length());
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c != '\\') {
				out.append(c);
				continue;
			}
			if (++i == value.length()) throw new IOException("line " + line + ": dangling escape");
			char e = value.charAt(i);
			switch (e) {
				case '\\': out.append('\\'); break;
				case 't': out.append('\t'); break;
				case 'n': out.append('\n'); break;
				case 'r': out.append('\r'); break;
				default: throw new IOException("line " + line + ": unknown escape \\" + e);
			}
		}
		return out.toString();
	}

	private static List<Record> read(Reader in) throws IOException {
		BufferedReader reader = in instanceof BufferedReader ? (BufferedReader) in : new BufferedReader(in);
		List<Record> records = new ArrayList<>();
		String text;
		int number = 0;
		while ((text = reader.readLine()) != null) {
			number++;
			if (text.isEmpty()) continue;
			String[] raw = text.split("\t", -1);
			List<String> fields = new ArrayList<>(raw.length);
			for (String f : raw) fields.add(unescape(f, number));
			records.add(new Record(number, fields));
		}
		return records;
	}

	private static final class Record {
		private final int line;
		private final List<String> fields;
		private int index = 1;

		Record(int line, List<String> fields) {
			this.line = line;
			this.fields = fields;
		}

		String kind() {
			return fields.get(0);
		}

		String next() throws IOException {
			if (index >= fields.size()) throw new IOException("line " + line + ": too few fields for " + kind());
			return fields.get(index++);
		}

		boolean flag() throws IOException {
			String value = next();
			if (value.equals("1")) return true;
			if (value.equals("0")) return false;
			throw new IOException("line " + line + ": expected 0 or 1, got " + value);
		}

		AccessEntry.Kind kindValue() throws IOException {
			String value = next();
			try {
				return AccessEntry.Kind.valueOf(value);
			} catch (IllegalArgumentException e) {
				throw new IOException("line " + line + ": unknown access kind " + value);
			}
		}

		List<String> list() throws IOException {
			String count = next();
			int n;
			try {
				n = Integer.parseInt(count);
			} catch (NumberFormatException e) {
				throw new IOException("line " + line + ": expected a count, got " + count);
			}
			List<String> values = new ArrayList<>(n);
			for (int i = 0; i < n; i++) values.add(next());
			return values;
		}

		IOException misplaced(String patchId) {
			return new IOException("line " + line + ": option of patch " + patchId + " does not follow that patch");
		}

		IOException unknown() {
			return new IOException("line " + line + ": unknown record kind " + kind());
		}
	}
}
