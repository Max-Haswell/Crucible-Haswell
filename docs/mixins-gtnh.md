# Mixin mods on HaswellCore (GTNH stack): UniMixins, GTNHLib, Hodgepodge

Russian version: [mixins-gtnh.ru.md](mixins-gtnh.ru.md).

HaswellCore stays out of the mixin stack: the core adds no loader exceptions for
`org.spongepowered.asm.*`, does not touch the FML tweaker chain and does not filter the
mod list. GTNH mods therefore run on the core exactly as they do on vanilla Forge 1614.
Below are the install rules that actually affect startup, plus what to look for in the
log.

## Install rules (these matter most)

1. **Put `+unimixins-all-1.7.10-0.3.2.jar` in `mods/` under a name starting with `+`.**
   UniMixins requires its jar to come first in alphabetical sort order (mods carrying
   mixins must not be discovered before the loader itself). If renaming the jar breaks
   anything, the prefix can be swapped for `!`.
   **When running through ServerWrapper (GravitLauncher) and the plus sign misbehaves:**
   `libraries/` and `mods/` file names go through `UnsafeFilenameComparator`, so UniMixins
   may end up sorting after a mixin-carrying mod - rename the jar to
   `!unimixins-all-1.7.10-0.3.2.jar` (the exclamation mark sorts before everything).
2. **Do not place other mixin loaders next to it**: separate `gtnhmixins`,
   `spongemixins`, `mixinbooterlegacy`, `grimoire`, `gasstation` jars together with
   `unimixins-all` produce duplicate mod sources and a startup crash. `unimixins-all`
   already bundles them.
3. **Hodgepodge, Angelica, ArchaicFix and other GTNH mods depend on UniMixins** - they
   need `unimixins-all` itself (or the module set), not an old standalone loader.
   Hodgepodge 2.7.x officially requires UniMixins 0.1.14+ and GTNHLib 0.2.2+; the
   0.3.2 generation covers both.
4. **GTNHLib 0.12.13** is an ordinary library mod; drop it in `mods/` with the rest, it
   needs no separate configuration. Keep it from the same build generation as UniMixins
   (0.3.2 <-> 0.12.x), as in the GTNH packs.
5. Client side: if a mod has a client component (Angelica etc.), the client must carry
   the same `+unimixins-all` + mod pair; otherwise FML kicks honestly at handshake (the
   "Client attempting to join with N mods" line shows only the count - the full list of
   client mods is toggled in `HaswellCore.yml` via
   `thermos.logging.clientModList: true`).
6. **lwjgl3ify is not needed on a dedicated server and must not sit in `mods/`** - it is a
   client-side layer (Java 17 + LWJGL 3). HaswellCore picks it up reflectively only when
   the mod is actually present; its absence on the server is normal, not an error.

## What to check in the log on the first boot with these mods

* `Forge Mod Loader has identified N mods to load` - N grows by the UniMixins sources
  (it provides several mod sources: `unimixins`, `unimixins-mixin`, `unimixins-compat`,
  `mixingasm`, `spongemixins`, `mixinbooterlegacy`, `gtnhmixins`, `mixinextras`);
* no `Duplicate mods` / `Failed to discover` - if they appear, a second mixin loader is
  present (rule 2);
* no `org.spongepowered.asm` lines inside the HaswellCore loader blocks - the core does
  not touch them;
* no "Attempted to load class ... for invalid side SERVER" (SideTransformer) - the
  classic crash of client-side mod code on a dedicated server; Hodgepodge does not
  cause it (it is server-safe), while a stray client-only mod in `mods/` does. Find the
  culprit in the stack trace, not in the obfuscated class name;
* player joins: the LoaderFix block stays silent by default (its "LoaderFix: ..." line
  appears only when a Gravit installation is visible - under ServerWrapper it is, and
  that is normal; it never affects joins);
* UniMixins/Hodgepodge tweakers start in the common FML order - the core does not filter
  the tweaker chain, and the lwjgl3ify transformers (com.sun/javax/...) activate only
  when lwjgl3ify itself is present.

## What the core does and does not do

* HaswellCore's loader exceptions cover only `pro.gravit.*` and
  `org.apache.logging.log4j.*` - mixin classes are transformed the standard way;
* the FML tweaker chain (`ServerLaunchWrapper`) is not filtered: UniMixins tweakers and
  coremods run in the common order;
* `HaswellCoreProtection` (the WorldGuard probe API) is disabled by default and has no
  bearing on the mixin stack;
* if a mod module uses the SpongePowered/Fabric/GTNH mixin fork **without** UniMixins'
  `compat` module, Forge may fail to detect it - the UniMixins docs then call for
  `-Dunimixins.compat.hackClasspathModDiscovery=true`; on the `+unimixins-all` + GTNH-mod
  combination this is usually not needed.