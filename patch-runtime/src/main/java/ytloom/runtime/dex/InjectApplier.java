package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import ytloom.runtime.LoomPatchException;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.sites.AtEntry;
import ytloom.runtime.sites.SiteMatcher;

import java.util.List;

/** Applies one {@link InjectEntry} to its target method. */
public final class InjectApplier {
	private InjectApplier() {
	}

	public static Method apply(Method target, InjectEntry inject) {
		AtEntry.Point point = inject.at().point();
		if (inject.kind().equals("INJECT") && point == AtEntry.Point.HEAD) return EntryInjector.inject(target, inject);
		MethodFrame frame = MethodFrame.open(target);
		frame.scratchBelowParams(1);
		List<Integer> sites = SiteMatcher.match(frame.code(), frame.bodyStart(), inject.at());
		if (sites.size() != inject.expectedMatches()) {
			throw new LoomPatchException(inject.at() + " in " + inject.owner() + "->" + inject.name() + inject.desc() + " matches "
					+ sites.size() + " sites, but the build found " + inject.expectedMatches() + "; an earlier patch probably changed the method");
		}
		MethodReference bridge = bridge(inject);
		String ret = target.getReturnType();
		for (int i = sites.size() - 1; i >= 0; i--) {
			int site = sites.get(i);
			switch (inject.kind() + " " + point) {
				case "INJECT RETURN":
				case "INJECT TAIL":
					if (ret.equals("V")) SiteEdits.callAt(frame, site, bridge, inject.callbackType(), inject.cancellable(), ret);
					else SiteEdits.passReturnValue(frame, site, bridge);
					break;
				case "INJECT INVOKE":
				case "INJECT FIELD":
				case "INJECT NEW":
				case "INJECT CONSTANT":
					if (inject.at().shift() == AtEntry.Shift.AFTER) {
						SiteEdits.callAfter(frame, withResult(frame, site), bridge, inject.callbackType(), inject.cancellable(), ret);
					} else {
						SiteEdits.callAt(frame, site, bridge, inject.callbackType(), inject.cancellable(), ret);
					}
					break;
				default:
					throw new LoomPatchException("Unsupported injector " + inject.kind() + " at " + point);
			}
		}
		return frame.finish();
	}

	/** A call's {@code move-result} belongs to it: "after the call" means after that. */
	private static int withResult(MethodFrame frame, int site) {
		List<? extends Instruction> insns = frame.code().getInstructions();
		boolean result = site + 1 < insns.size() && insns.get(site + 1).getOpcode().name().startsWith("MOVE_RESULT");
		return result ? site + 1 : site;
	}

	static MethodReference bridge(InjectEntry inject) {
		return new ImmutableMethodReference(inject.bridgeOwner(), inject.bridgeName(), EntryInjector.parameterTypes(inject.bridgeDesc()),
				EntryInjector.returnType(inject.bridgeDesc()));
	}
}
