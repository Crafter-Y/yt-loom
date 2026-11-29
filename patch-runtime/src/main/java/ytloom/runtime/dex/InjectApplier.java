package ytloom.runtime.dex;

import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import ytloom.runtime.LoomPatchException;
import ytloom.runtime.data.InjectEntry;
import ytloom.runtime.sites.AtEntry;
import ytloom.runtime.sites.SiteMatcher;

import java.util.ArrayList;
import java.util.List;

/** Applies one {@link InjectEntry} to its target method. */
public final class InjectApplier {
	private InjectApplier() {
	}

	public static Method apply(Method target, InjectEntry inject) {
		AtEntry.Point point = inject.at().point();
		if (inject.kind().equals("INJECT") && point == AtEntry.Point.HEAD && inject.shares().isEmpty()) {
			// plain HEAD injects run before the parameter copies, in the order they were applied, as Mixin's do
			MethodFrame head = MethodFrame.open(target);
			head.addHeadBlock(new HeadBlock(bridge(inject), inject.cancellable(), inject.callbackType()));
			return head.finish();
		}
		MethodFrame frame = MethodFrame.open(target);
		frame.scratchBelowParams(1);
		if (!inject.shares().isEmpty()) {
			String type = inject.callbackType();
			String localRef = type.substring(0, type.lastIndexOf('/') + 1) + "LocalRef;";
			int[] registers = new int[inject.shares().size()];
			for (int i = 0; i < registers.length; i++) registers[i] = frame.share(inject.shares().get(i), localRef);
			frame.passShares(registers);
		}
		List<Integer> candidates = SiteMatcher.candidates(frame.code(), frame.bodyStart(), inject.at());
		if (candidates.size() != inject.expectedMatches()) {
			throw new LoomPatchException(describe(inject) + " matches " + candidates.size() + " sites, but the build found " + inject.expectedMatches() + "; an earlier patch probably changed the method");
		}
		List<Integer> sites = SiteMatcher.select(candidates, inject.at());
		MethodReference bridge = bridge(inject);
		String ret = target.getReturnType();
		for (int i = sites.size() - 1; i >= 0; i--) {
			int site = sites.get(i);
			switch (inject.kind() + " " + point) {
				case "INJECT HEAD":
					// With shares: right after the frame header, which creates them.
					SiteEdits.callAfter(frame, site - 1, bridge, inject.callbackType(), inject.cancellable(), ret);
					break;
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
				case "MODIFY_RETURN_VALUE RETURN":
				case "MODIFY_RETURN_VALUE TAIL":
					SiteEdits.passReturnValue(frame, site, bridge);
					break;
				case "MODIFY_EXPRESSION_VALUE INVOKE":
				case "WRAP_OPERATION INVOKE":
				case "REDIRECT INVOKE":
				case "WRAP_WITH_CONDITION INVOKE":
				case "MODIFY_ARG INVOKE":
				case "MODIFY_ARGS INVOKE":
				case "MODIFY_RECEIVER INVOKE":
					SiteEdits.replaceInvoke(frame, site, bridge);
					break;
				case "MODIFY_EXPRESSION_VALUE FIELD":
				case "WRAP_OPERATION FIELD":
				case "REDIRECT FIELD":
				case "WRAP_WITH_CONDITION FIELD":
					SiteEdits.replaceFieldAccess(frame, site, bridge);
					break;
				case "MODIFY_EXPRESSION_VALUE NEW": {
					int init = SiteMatcher.constructorCall(frame.code().getInstructions(), site);
					if (init < 0) throw new LoomPatchException(describe(inject) + ": the object made at " + site + " is copied before construction");
					SiteEdits.passValueAfter(frame, init, register(frame, site), valueType(bridge), bridge);
					break;
				}
				case "WRAP_OPERATION NEW":
				case "REDIRECT NEW": {
					int init = SiteMatcher.constructorCall(frame.code().getInstructions(), site);
					if (init < 0) throw new LoomPatchException(describe(inject) + ": the object made at " + site + " is copied before construction");
					SiteEdits.replaceConstruction(frame, site, init, bridge);
					break;
				}
				case "MODIFY_EXPRESSION_VALUE CONSTANT":
					SiteEdits.passValueAfter(frame, site, register(frame, site), valueType(bridge), bridge);
					break;
				default:
					throw new LoomPatchException("Unsupported injector " + inject.kind() + " at " + point);
			}
		}
		return frame.finish();
	}

	private static String describe(InjectEntry inject) {
		return inject.at() + " in " + inject.owner() + "->" + inject.name() + inject.desc();
	}

	private static int register(MethodFrame frame, int site) {
		return ((OneRegisterInstruction) frame.code().getInstructions().get(site)).getRegisterA();
	}

	/** The type value bridges take first and return. */
	private static String valueType(MethodReference bridge) {
		return bridge.getParameterTypes().get(0).toString();
	}

	/** A call's {@code move-result} belongs to it: "after the call" means after that. */
	private static int withResult(MethodFrame frame, int site) {
		List<? extends Instruction> insns = frame.code().getInstructions();
		boolean result = site + 1 < insns.size() && insns.get(site + 1).getOpcode().name().startsWith("MOVE_RESULT");
		return result ? site + 1 : site;
	}

	public static MethodReference bridge(InjectEntry inject) {
		return new ImmutableMethodReference(inject.bridgeOwner(), inject.bridgeName(), parameterTypes(inject.bridgeDesc()),
				returnType(inject.bridgeDesc()));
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
