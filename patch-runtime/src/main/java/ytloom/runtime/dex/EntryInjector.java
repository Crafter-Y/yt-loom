package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import ytloom.runtime.data.InjectEntry;

import java.util.ArrayList;
import java.util.List;

/** Inserts a bridge call at the entry of a dex method; blocks run in the order they were applied, as Mixin's injects do. */
public final class EntryInjector {
	private EntryInjector() {
	}

	public static Method inject(Method target, InjectEntry inject) {
		MethodFrame frame = MethodFrame.open(target);
		frame.addHeadBlock(new HeadBlock(new ImmutableMethodReference(inject.bridgeOwner(), inject.bridgeName(),
				parameterTypes(inject.bridgeDesc()), returnType(inject.bridgeDesc())), inject.cancellable(), inject.callbackType()));
		return frame.finish();
	}

	static String returnType(String desc) {
		return desc.substring(desc.indexOf(')') + 1);
	}

	/** Parameter types of a dex method descriptor {@code (Lcom/a;IJ)V}. */
	static List<String> parameterTypes(String desc) {
		List<String> types = new ArrayList<>();
		int i = 1;
		while (desc.charAt(i) != ')') {
			int start = i;
			while (desc.charAt(i) == '[') i++;
			if (desc.charAt(i) == 'L') i = desc.indexOf(';', i);
			types.add(desc.substring(start, ++i));
		}
		return types;
	}
}
