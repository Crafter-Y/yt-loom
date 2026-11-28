package ytloom.testing;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableField;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.googlecode.d2j.dex.Dex2jar;
import ytloom.runtime.PatcherAdapter;


import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** A patcher stand-in: a mutable map of the classes of an APK. */
public final class FakeAdapter implements PatcherAdapter {
	public final Map<String, ClassDef> classes = new LinkedHashMap<>();

	public FakeAdapter() {
	}

	/** The classes of every {@code classes*.dex} of {@code apk}. */
	public FakeAdapter(Path apk) throws IOException {
		try (ZipFile zip = new ZipFile(apk.toFile())) {
			for (ZipEntry entry : Collections.list(zip.entries())) {
				if (!entry.getName().startsWith("classes") || !entry.getName().endsWith(".dex")) continue;
				byte[] dex = zip.getInputStream(entry).readAllBytes();
				for (ClassDef c : new DexBackedDexFile(Opcodes.getDefault(), dex).getClasses()) classes.putIfAbsent(c.getType(), ImmutableClassDef.of(c));
			}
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
	public void addInterface(String type, String interfaceType) {
		ClassDef c = classes.get(type);
		List<String> interfaces = new ArrayList<>(c.getInterfaces());
		if (!interfaces.contains(interfaceType)) interfaces.add(interfaceType);
		classes.put(type, new ImmutableClassDef(c.getType(), c.getAccessFlags(), c.getSuperclass(), interfaces, c.getSourceFile(),
				c.getAnnotations(), c.getFields(), c.getMethods()));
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
			methods.replaceAll(m -> m.getName().equals(name) && desc(m).equals(descWithReturn)
					? new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(), m.getReturnType(), flags,
					m.getAnnotations(), m.getHiddenApiRestrictions(), m.getImplementation()) : m);
			return methods;
		}, classes.get(owner).getAccessFlags());
	}

	/** Adds or replaces a class, e.g. an extension class. */
	public void put(ClassDef cls) {
		classes.put(cls.getType(), ImmutableClassDef.of(cls));
	}

	/** Writes the classes as dex, turns them back into JVM classes with dex2jar and loads them. */
	public ClassLoader load(ClassLoader parent) throws IOException {
		Path dir = Files.createDirectories(Path.of("build/fake-adapter"));
		DexPool pool = new DexPool(Opcodes.getDefault());
		classes.values().forEach(pool::internClass);
		Path dex = Files.createTempFile(dir, "patched", ".dex");
		pool.writeTo(new FileDataStore(dex.toFile()));
		Path jar = Files.createTempFile(dir, "patched", ".jar");
		Files.delete(jar);
		Dex2jar.from(Files.readAllBytes(dex)).computeFrames(true).to(jar);
		return new URLClassLoader(new URL[]{jar.toUri().toURL()}, parent);
	}

	private static String desc(Method m) {
		return "(" + String.join("", m.getParameterTypes()) + ")" + m.getReturnType();
	}
}
