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
2. **Do not place other mixin loaders next to it**: separate `gtnhmixins`,
   `spongemixins`, `mixinbooterlegacy`, `grimoire`, `gasstation` jars together with
   `unimixins-all` produce duplicate mod sources and a startup crash. `unimixins-all`
   already bundles them.
3. **Hodgepodge, Angelica, ArchaicFix and other GTNH mods depend on UniMixins** - they
   need `unimixins-all` itself (or the module set), not an old standalone loader.
4. **GTNHLib 0.12.13** is an ordinary library mod; drop it in `mods/` with the rest, it
   needs no separate configuration. Keep it from the same build generation as UniMixins
   (0.3.2 <-> 0.12.x), as in the GTNH packs.
5. Client side: if a mod has a client component (Angelica etc.), the client must carry
   the same `+unimixins-all` + mod pair; otherwise FML kicks honestly at handshake (the
   "Client attempting to join with N mods" line shows only the count - the full list of
   client mods is toggled in `HaswellCore.yml` via
   `thermos.logging.clientModList: true`).

## What to check in the log on the first boot with these mods

* `Forge Mod Loader has identified N mods to load` - N grows by the UniMixins sources
  (it provides several mod sources: `unimixins`, `unimixins-mixin`, `unimixins-compat`,
  `mixingasm`, `spongemixins`, `mixinbooterlegacy`, `gtnhmixins`, `mixinextras`);
* no `Duplicate mods` / `Failed to discover` - if they appear, a second mixin loader is
  present (rule 2);
* no `org.spongepowered.asm` lines inside the HaswellCore loader blocks - the core does
  not touch them;
* player joins: the LoaderFix block stays silent (by default) and the join line shows
  only the client-mod count.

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