# Frame safety: recomputing stale StackMapTables on modern JDKs

The `haswell.asm.frameSafety` setting (**off** by default) and the
`io.github.haswellcore.asm.AsmFrameSafetyTransformer` transformer.
Russian version: [asm-frame-safety.ru.md](asm-frame-safety.ru.md).

## What breaks and why

SpongePowered Mixin (and unimixins, which is how the GTNH stack applies mixins) usually recomputes
methods with `COMPUTE_MAXS` only and leaves the StackMapTable alone. The class ends up with stale
frames and the split verifier rejects it:

```
java.lang.VerifyError: Expecting a stackmap frame at branch target N
```

The textbook case is `ChunkProviderServer.func_73153_a`: Dynmap reflectively scans that class's
fields in `postInit`, the reflective load fails verification, and the server never reaches `Done`.
`-Xverify:none` hides the problem too, but disables verification for *every* class; this transformer
repairs only what is broken and keeps the verifier on.

| Java | Behaviour |
|---|---|
| 8 | the verifier fails over to the old type-inference algorithm and accepts the stale frame. **The transformer is refused on Java 8** and the console says so |
| 9+ | the split verifier is in play and rejects stale frames. Measured upstream on 21-25 (GraalVM 25, verifier on, ~62-mod pack) |

HaswellCore advertises Java 8-21 support (the `[HaswellCore] HaswellCore now supports Java 8-21...`
boot line, and the acceptance criteria in
[haswellcore-change-request.md](haswellcore-change-request.md): "the server starts on Java 8 and on
Java 21"), so this is squarely our problem to solve.

## How to enable it

In `HaswellCore.yml`:

```yaml
haswell:
  asm:
    frameSafety: true          # default false
    frameSafetyScope: net.minecraft.
```

Or as a JVM flag, which overrides the config in both directions:

```
-Dhaswellcore.frameSafety=true
-Dhaswellcore.frameSafety.scope=net.minecraft.,com.example.mod.
-Dhaswellcore.frameSafety.debug=true          # log every recompute
-Dhaswellcore.frameSafety.debugClass=ChunkProviderServer   # dump pre/post .class (this is the default)
```

Dumps go to `java.io.tmpdir` (not a hardcoded `/tmp` - our servers also run on Windows).

`frameSafetyScope` is a comma-separated prefix list: only classes whose deobfuscated name starts with
one of the prefixes get recomputed. `all` (or an empty value) means every class.

## What enabling it costs

Every in-scope class is re-read and rewritten at load time, and `COMPUTE_FRAMES` is not cheap. On a
pack with a few thousand `net.minecraft.*` classes that measurably lengthens boot. That is why the
setting is off by default: our acceptance rule is that "no item changes default behaviour unless it
is explicitly stated to" ([haswellcore-change-request.md](haswellcore-change-request.md)).

An enabled run always announces itself with one console line:

```
[HaswellCore] Frame safety is on: StackMapTables will be recomputed as the last transform step for scope 'net.minecraft.'...
```

If it is enabled but the JVM is Java 8, that line is replaced by:

```
[HaswellCore] haswell.asm.frameSafety is enabled, but the server runs on Java 1.8: stale StackMapTables are accepted on this JVM, so the frame-safety transformer was not registered.
```

## How it works

* **`AsmFrameSafetyTransformer`** - a plain `IClassTransformer`. On its first call it moves itself to
  the **tail** of the `LaunchClassLoader` transformer chain, so the recompute happens after every
  other transformer (Mixin included) has done its `COMPUTE_MAXS` pass. It never breaks a class: any
  failure returns the input bytes unchanged. Our own classes (`io.github.haswellcore.*`) and
  lwjgl3ify classes (`me.eigenraven.lwjgl3ify`) are left alone.
* **`SafeAsmClassWriter`** - a `ClassWriter` with `COMPUTE_FRAMES` and a safe `getCommonSuperClass`:
  `java.*`/`javax.*`/`sun.*`/`jdk.*`/`com/sun/*` types resolve through `Class.forName` (they are
  already loaded and never transformed), everything else is read from the loader's bytes as a
  **header only** (super + interfaces) with SRG<->obf mapping through `FMLDeobfuscatingRemapper`
  (resolved reflectively from the Forge jar; when it is missing the mapping is simply skipped, which
  is not fatal). An unresolvable type collapses to `java/lang/Object`. We never throw: an exception
  would abort the whole recompute and hand the class back with its broken frames intact.

One detail that is easy to get wrong: `SafeAsmClassWriter` deliberately does **not** pass the
`ClassReader` to `super(...)`. `ClassWriter(ClassReader, flags)` enables the "copy unmodified methods
byte-for-byte" optimization - including their original StackMapTable - which silently turns the
recompute into a no-op (input == output).

## Provenance and what we have not verified

Ported from [CrucibleMC/Crucible PR #193](https://github.com/CrucibleMC/Crucible/pull/193)
(GPL-3.0, by GribanovIvan) - "Java 24/25 support: recompute stale StackMapTables + JEP 486".
The licences match (this project is GPL-3.0) and the authorship is preserved in the javadoc of both
classes.

Three deliberate deviations from upstream:

1. **Off by default, and refused on Java 8.** Upstream enables the flag unconditionally with no JVM
   version gate, so on Java 8 it would recompute frames nobody needs and only cost boot time.
2. **The reorder mechanism is upstream's, verbatim** (copy-and-swap: build a fresh `ArrayList`, then
   `Field.set`), even though mutating the list in place looks simpler. Deliberately: the reorder runs
   from inside `transform()`, i.e. while `LaunchClassLoader` is itself iterating that list. An
   in-place mutation would either throw `ConcurrentModificationException` into the loader's own loop
   (a guaranteed failure on the first class load, not a rare race) or make an index-based loop run
   some transformers twice. Swapping in a new list avoids both: the in-flight iteration stays on the
   old object and every later load picks up the new one. The cost is that a `CopyOnWriteArrayList`
   inside `LaunchClassLoader` would be replaced by a plain `ArrayList` - acceptable, because
   transformers are registered almost exclusively during boot.
3. **`-Dhaswellcore.frameSafety.scope=...` actually works.** Upstream only documents that flag; the
   code reads the scope from the config alone.

What we have **not** verified: this workspace has neither a JDK 21+ nor a Mixin pack to run, so the
build is checked by CI (JDK 8) and the runtime on modern JDKs is not. The code is ported faithfully
(only the package, the config class and the system-property prefix were renamed). If somebody hits a
`VerifyError` on Java 17/21, try `-Dhaswellcore.frameSafety=true` first and file the issue in our
tracker, not upstream.

Related: [mixins-gtnh.md](mixins-gtnh.md) (what the core does with the GTNH/Mixin stack).