package ytloom.build.ext;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class Relocator {
	private Relocator() {
	}

	public static Map<String, byte[]> relocate(Map<String, byte[]> classes, Map<String, String> packagePrefixMap) {
		List<Map.Entry<String, String>> prefixes = packagePrefixMap.entrySet().stream()
				.sorted(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getKey().length()).reversed())
				.toList();
		Remapper remapper = new Remapper() {
			@Override
			public String map(String internalName) {
				for (Map.Entry<String, String> e : prefixes) {
					if (internalName.startsWith(e.getKey())) return e.getValue() + internalName.substring(e.getKey().length());
				}
				return internalName;
			}

			@Override
			public Object mapValue(Object value) {
				if (value instanceof String s && !s.isEmpty()) {
					boolean dotted = s.indexOf('/') < 0;
					String internal = s.replace('.', '/');
					if (classes.containsKey(internal)) {
						String moved = map(internal);
						return dotted ? moved.replace('/', '.') : moved;
					}
				}
				return super.mapValue(value);
			}
		};
		Map<String, byte[]> out = new TreeMap<>();
		classes.forEach((name, bytes) -> {
			ClassWriter writer = new ClassWriter(0);
			new ClassReader(bytes).accept(new ClassRemapper(writer, remapper), 0);
			out.put(remapper.map(name), writer.toByteArray());
		});
		return out;
	}
}
