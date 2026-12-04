package io.github.haswellcore.asm;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import io.github.haswellcore.HaswellCoreConfigs;
import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraft.launchwrapper.Launch;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;

/**
 * Recomputes StackMapTables ({@code COMPUTE_FRAMES}) as the <b>last</b> transform-chain step so classes
 * left with stale frames by upstream {@code COMPUTE_MAXS} transformers pass the split bytecode
 * verifier. Uses the deobf-aware, never-throwing {@link SafeAsmClassWriter}. Runs last by self-reordering
 * to the tail of the LaunchClassLoader transformer list. Never breaks a class: any failure returns the
 * input unchanged.
 *
 * <p>Why this exists: a SpongePowered Mixin / unimixins pass that recomputes only {@code COMPUTE_MAXS}
 * leaves the StackMapTable of the methods it rewrote stale, and the split verifier rejects such a class
 * with {@code VerifyError: Expecting a stackmap frame at branch target N}. The textbook case is
 * {@code ChunkProviderServer.func_73153_a}, which Dynmap reflectively scans for fields in postInit: the
 * server dies before {@code Done}. Java 8 does not show this (its verifier fails over to the old
 * type-inference verifier for these class files); modern JDKs (21-25 measured) do, on every Mixin-heavy
 * pack. {@code -Xverify:none} also hides it, but drops verification for <em>every</em> class - this
 * transformer repairs only what is broken and keeps the verifier on.
 *
 * <p>This complements an ASM-safety plugin such as RFB's {@code rfb-asm-safety}, which only makes
 * {@code getCommonSuperClass} safe <em>when a transformer already recomputes frames</em>; it does not
 * force a recompute on a class whose stale frame a {@code COMPUTE_MAXS}-only pass baked in.
 *
 * <p><b>HaswellCore specifics.</b> Disabled by default ({@code haswell.asm.frameSafety} in
 * HaswellCore.yml) and refused on Java 8, where the repair is unnecessary - see
 * {@code docs/asm-frame-safety.ru.md}. {@code -Dhaswellcore.frameSafety=true|false} overrides the config
 * either way; {@code -Dhaswellcore.frameSafety.scope=...} overrides the scope;
 * {@code -Dhaswellcore.frameSafety.debug=true} logs every recompute outcome and dumps the pre/post bytes
 * of classes named in {@code -Dhaswellcore.frameSafety.debugClass=...} (default: ChunkProviderServer) into
 * the JVM temp directory.
 *
 * <p>Ported from CrucibleMC/Crucible (GPL-3.0); original implementation by GribanovIvan,
 * <a href="https://github.com/CrucibleMC/Crucible/pull/193">Crucible PR #193</a>. Three deliberate
 * deviations: it is off by default and refused on Java 8 (upstream enables it unconditionally, with no
 * JVM version gate), debug dumps go to {@code java.io.tmpdir} instead of a hardcoded {@code /tmp} (our
 * servers run on Windows too), and {@code -Dhaswellcore.frameSafety.scope=...} is actually wired up
 * (upstream documents that flag but only ever reads the scope from the config). The chain reorder
 * itself is upstream's copy-and-swap, kept verbatim - see {@link #ensureRunsLast()}.
 */
public final class AsmFrameSafetyTransformer implements IClassTransformer {

    private static final Field TRANSFORMERS_FIELD = resolveTransformersField();
    private static final boolean DEBUG = Boolean.getBoolean("haswellcore.frameSafety.debug");
    private static final String DEBUG_CLASS =
        System.getProperty("haswellcore.frameSafety.debugClass", "ChunkProviderServer");
    /**
     * Only recompute classes whose (deobf) name starts with one of these comma-separated prefixes -
     * the stale frames the verifier rejects come from COMPUTE_MAXS-only Mixin/coremod passes,
     * which overwhelmingly target {@code net.minecraft.*}. Recomputing every class would needlessly read+
     * rewrite thousands of mod classes at load time. Configured via {@code haswell.asm.frameSafetyScope}
     * in HaswellCore.yml ({@code all} or empty = everything), overridable with
     * {@code -Dhaswellcore.frameSafety.scope=...}.
     */
    private static final String[] SCOPE = parseScope(resolveScope());

    private static String resolveScope() {
        final String fromProperty = System.getProperty("haswellcore.frameSafety.scope");
        if (fromProperty != null) return fromProperty;
        return HaswellCoreConfigs.configs.haswell_asm_frameSafetyScope;
    }

    private static String[] parseScope(String raw) {
        if (raw == null) return new String[0];
        raw = raw.trim();
        if (raw.isEmpty() || raw.equalsIgnoreCase("all")) return new String[0]; // empty = everything
        String[] parts = raw.split(",");
        for (int i = 0; i < parts.length; i++) parts[i] = parts[i].trim();
        return parts;
    }

    private static boolean inScope(String transformedName) {
        if (SCOPE.length == 0) return true; // "all"
        if (transformedName == null) return false;
        for (String p : SCOPE) if (!p.isEmpty() && transformedName.startsWith(p)) return true;
        return false;
    }

    private static Field resolveTransformersField() {
        try {
            Field f = Launch.classLoader.getClass().getDeclaredField("transformers");
            f.setAccessible(true);
            return f;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        ensureRunsLast();
        if (basicClass == null) return null;
        // never recompute our own writer/transformer, nor the external lwjgl3ify classes (which carry
        // transformerExclusions and must reach the verifier untouched).
        if (name != null && (name.startsWith("io.github.haswellcore.")
            || name.startsWith("me.eigenraven.lwjgl3ify"))) return basicClass;
        if (!inScope(transformedName)) return basicClass;

        final boolean dbg = DEBUG && transformedName != null && transformedName.contains(DEBUG_CLASS);
        if (dbg) dump(transformedName + ".pre", basicClass);
        try {
            ClassReader reader = new ClassReader(basicClass);
            SafeAsmClassWriter writer = new SafeAsmClassWriter(reader, ClassWriter.COMPUTE_FRAMES);
            reader.accept(writer, 0);
            byte[] out = writer.toByteArray();
            if (dbg) {
                dump(transformedName + ".post", out);
                System.out.println("[HaswellCore][frameSafety] recomputed OK: " + transformedName);
            }
            return out;
        } catch (Throwable t) {
            if (dbg) {
                System.out.println("[HaswellCore][frameSafety] recompute THREW for " + transformedName + ": " + t);
                t.printStackTrace(System.out);
            }
            return basicClass;
        }
    }

    private static void dump(String tag, byte[] bytes) {
        try {
            final String dir = System.getProperty("java.io.tmpdir", ".");
            File f = new File(dir, "framedbg-" + tag.replace('/', '.') + ".class");
            FileOutputStream fos = new FileOutputStream(f);
            try {
                fos.write(bytes);
            } finally {
                fos.close();
            }
            System.out.println("[HaswellCore][frameSafety] dumped " + f + " (" + bytes.length + " bytes)");
        } catch (Throwable ignored) {
            // no-op
        }
    }

    /**
     * Moves this transformer to the tail of the LaunchClassLoader chain, so frames are recomputed after
     * every other transformer (including Mixin) has already done its {@code COMPUTE_MAXS} pass.
     *
     * <p>The chain is <b>copied and swapped</b> rather than reordered in place, and that is deliberate:
     * this runs from inside {@code transform()}, i.e. while the loader is itself iterating the list.
     * Mutating the list in place would either throw {@code ConcurrentModificationException} into the
     * loader's own iteration (an {@code ArrayList} with an iterator - a guaranteed failure on the first
     * class load, not a rare race) or make an index-based loop visit some transformers twice. Swapping
     * in a fresh list leaves the in-flight iteration on the old object, and every later load picks up
     * the new one. Best effort: any failure leaves the chain untouched and the class is simply not
     * repaired.
     */
    @SuppressWarnings("unchecked")
    private void ensureRunsLast() {
        final Field f = TRANSFORMERS_FIELD;
        if (f == null) return;
        try {
            final List<IClassTransformer> current = (List<IClassTransformer>) f.get(Launch.classLoader);
            if (current == null || current.isEmpty()) return;
            if (current.get(current.size() - 1) == this) return;
            final int idx = current.indexOf(this);
            if (idx < 0) return;
            final List<IClassTransformer> next = new ArrayList<IClassTransformer>(current.size());
            for (int i = 0; i < current.size(); i++) {
                if (i != idx) next.add(current.get(i));
            }
            next.add(this);
            f.set(Launch.classLoader, next);
        } catch (Throwable ignored) {
            // best-effort
        }
    }
}