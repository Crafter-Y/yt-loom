package ytloom.runtime;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableField;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.zip.ZipFile;

/** A patcher stand-in: a mutable map of the classes of an APK. */
final class FakeAdapter implements PatcherAdapter {
	final Map<String, ClassDef> classes = new LinkedHashMap<>();

	FakeAdapter() {
	}

	FakeAdapter(Path apk) throws IOException {
		try (ZipFile zip = new ZipFile(apk.toFile())) {
			byte[] dex = zip.getInputStream(zip.getEntry("classes.dex")).readAllBytes();
			for (ClassDef c : new DexBackedDexFile(Opcodes.getDefault(), dex).getClasses()) classes.put(c.getType(), ImmutableClassDef.of(c));
		}
	}

	@Override
	public ClassDef findClass(String type) {
		return classes.get(type);
	}

	private void rebuild(String type, UnaryOperator<List<Field>> fields, UnaryOperator<List<Method>> methods, int flags) {
		ClassDef c = classes.get(type);
		classes.put(type, new ImmutableClassDef(c.getType(), flags, c.getSuperclass(), c.getInterfaces(), c.getSourceFile(),
				c.getAnnotations(), fields.apply(list(c.getFields())), methods.apply(list(c.getMethods()))));
	}

	private static <T> List<T> list(Iterable<? extends T> items) {
		List<T> list = new ArrayList<>();
		items.forEach(list::add);
		return list;
	}

	@Override
	public void replaceMethod(String ownerType, Method oldMethod, Method newMethod) {
		rebuild(ownerType, f -> f, methods -> {
			methods.removeIf(m -> m.getName().equals(oldMethod.getName()) && m.getParameterTypes().equals(oldMethod.getParameterTypes())
					&& m.getReturnType().equals(oldMethod.getReturnType()));
			methods.add(newMethod);
			return methods;
		}, classes.get(ownerType).getAccessFlags());
	}

	@Override
	public boolean addField(String ownerType, Field field) {
		ClassDef c = classes.get(ownerType);
		for (Field f : c.getFields()) {
			if (f.getName().equals(field.getName()) && f.getType().equals(field.getType())) return false;
		}
		rebuild(ownerType, fields -> {
			fields.add(field);
			return fields;
		}, m -> m, c.getAccessFlags());
		return true;
	}

	@Override
	public boolean addMethod(String ownerType, Method method) {
		ClassDef c = classes.get(ownerType);
		for (Method m : c.getMethods()) {
			if (m.getName().equals(method.getName()) && m.getParameterTypes().equals(method.getParameterTypes())) return false;
		}
		rebuild(ownerType, f -> f, methods -> {
			methods.add(method);
			return methods;
		}, c.getAccessFlags());
		return true;
	}

	@Override
	public void setClassAccess(String type, int flags) {
		rebuild(type, f -> f, m -> m, flags);
	}

	@Override
	public void setFieldAccess(String owner, String name, String type, int flags) {
		rebuild(owner, fields -> {
			fields.replaceAll(f -> f.getName().equals(name) && f.getType().equals(type)
					? new ImmutableField(f.getDefiningClass(), f.getName(), f.getType(), flags, f.getInitialValue(), f.getAnnotations(),
					f.getHiddenApiRestrictions()) : f);
			return fields;
		}, m -> m, classes.get(owner).getAccessFlags());
	}

	@Override
	public void setMethodAccess(String owner, String name, String descWithReturn, int flags) {
		rebuild(owner, f -> f, methods -> {
			methods.replaceAll(m -> m.getName().equals(name) && LoomPatchRuntime.desc(m).equals(descWithReturn)
					? new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(), m.getReturnType(), flags,
					m.getAnnotations(), m.getHiddenApiRestrictions(), m.getImplementation()) : m);
			return methods;
		}, classes.get(owner).getAccessFlags());
	}
}
