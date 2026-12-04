# Готовые тексты issue для апстрима (опубликуются от твоего аккаунта)

Токен GitHub в рабочей песочнице агента не имеет прав на создание issue в
чужих репозиториях (`Resource not accessible by integration`), поэтому тексты
подготовлены здесь и ждут публикации. Каждый issue - готовый к вставке текст на
английском (апстрим-репозитории ведут переписку по-английски), с анализом
первопричины и предложением исправления. Ссылки на эти issue добавлены в
`docs/mixins-gtnh.ru.md` / `.md` после публикации.

## Как опубликовать

1. Открой репозиторий, затем Issues → New issue.
2. Вставь заголовок и тело из секции ниже.
3. Пришли ссылку - я впишу её в документацию.

---

## Issue 1 — LegacyModdingMC/UniMixins

> **Локально исправлено (HaswellCore, v66+):** поток запуска переименовывается в `main`
> в `onConstruction` RFB-плагина - ровно то, ради чего RFB держит строку вызова
> `rfb$realLaunch` на 35 (< 132, см. комментарий в Launch.java:31) и ради чего
> эвристика и была спроектирована. ERROR больше не порождается, фаза Mixin остаётся
> `PREINIT` (без изменений). `ConsoleNoiseFilter` (v65) оставлен как страховка.
> Issue всё равно стоит опубликовать: эвристика не должна зависеть от имени потока -
> она ложно срабатывает у любого лаунчера, запускающего сервер не из `main`.

**Заголовок:**
`MixinServiceLaunchWrapper.init(): false-positive "doInit() called during a tweak constructor!" when the server is launched from a non-main thread`

**Тело:**

## Environment

- `+unimixins-all-1.7.10-0.3.2` (mixin 0.8.7 fork) + GTNHLib 0.12.14 + Hodgepodge 2.8.19 on a 1.7.10 dedicated server
- Server core: HaswellCore (Crucible fork), launched through RetroFuturaBootstrap 1.1.0
- Launcher: GravitLauncher ServerWrapper, which invokes `cpw.mods.fml.relauncher.ServerLaunchWrapper.main` reflectively from one of its own service threads (not the JVM `main` thread)

## What happens

Every startup logs, right after `Installing tweaker org.spongepowered.asm.launch.MixinTweaker`:

```
[ERROR] MixinBootstrap.doInit() called during a tweak constructor!
```

Initialization then completes normally (`SpongePowered MIXIN Subsystem ...`, `Initialised Mixin FML Remapper Adapter`, all GTNH mixins apply, gameplay works). The message is purely cosmetic, but it is ERROR-level and scares server admins.

## Root cause

`MixinServiceLaunchWrapper.init()` does:

```java
if (MixinServiceLaunchWrapper.findInStackTrace("net.minecraft.launchwrapper.Launch", "launch") < 4) {
    MixinServiceLaunchWrapper.logger.error("MixinBootstrap.doInit() called during a tweak constructor!");
}
```

and `findInStackTrace` returns **0** immediately when the current thread is not named `main`:

```java
if (!"main".equals(currentThread.getName())) {
    return 0;
}
```

So on any launcher that starts the server from a worker thread (GravitLauncher and many others), the check returns `0 < 4` and fires - regardless of the actual call site, which here is the normal production path: `acceptOptions` invoked from inside `Launch.launch` (RFB 1.1.0 line ~234).

This is not specific to any one launcher: the same ERROR appears in plain vanilla Forge dev launches where the thread is named `Client thread` (publicly visible example: a Gradle-run 1.7.10 dev client log showing `[Client thread/ERROR]: MixinBootstrap.doInit() called during a tweak constructor!`).

## Why renaming the thread to `main` is actually safe here

The line number `findInStackTrace` would return with a `main`-named thread is the line of the `rfb$realLaunch(args)` call inside RFB 1.1.0's `Launch.launch` - **line 35**, deliberately kept below 132 by RFB (see the comment at Launch.java:31: "Hack for mixin line-number-based stacktrace detection, the line number of the realLaunch() call has to be less than 132", linking straight to `getInitialPhase()`). So `35 <= 132` and `getInitialPhase()` still returns `Phase.PREINIT` - exactly what the current `0 -> PREINIT` mapping already gives - while `35 >= 4` suppresses the false ERROR. HaswellCore v66 does precisely this rename (in its RFB plugin's `onConstruction`, which runs inside `rfb$realLaunch` before the tweaker-construction loop, so the launch frame is on the stack and the rename provably precedes the heuristic).

The heuristic should still not depend on the thread name - dev environments (`Client thread`) and every other worker-thread launcher hit the same false positive - but for RFB-based launches the rename is a safe, behaviour-preserving local fix. It would only become a trade-off on a launch stack whose `Launch.launch` delegation line exceeds 132, where a `main`-named thread would instead flip the phase to `DEFAULT` and log `Initialising mixin subsystem after game pre-init phase! Some mixins may be skipped.`

## Suggested fix

Make the heuristic actually reflect its intent:

- resolve the `Launch.launch` frame independently of the thread name (drop the `main` early-return, or fall back to scanning the stack anyway), and only log when the frame is genuinely absent or the call happens outside the tweaker flow; or
- downgrade this particular message to `debug`/`warn`, since being called from `acceptOptions` during a tweaker installation is the designed production path.

Happy to test a patch against the GTNH stack if helpful.

---

## Issue 2 — GTNewHorizons/GTNHLib

> **Локально подавлено (HaswellCore, v78+):** сообщение «Unable to find team for
> player» добавлено в `ConsoleNoiseFilter` (консольный слой). Это benign-баг
> логирования самого GTNHLib, а не дефект ядра: `getTeamByPlayer` пишет ERROR на
> штатном null-пути, который `getOrCreateTeam` проходит при первом входе, и затем
> команда всё равно создаётся - вход проходит, данные не теряются. Первичного
> поведенческого фикса без трансформации класса внутри RFB-загрузчика GTNHLib
> (хрупко между релизами) нет, поэтому подавление живёт на консольном слое;
> `logs/latest.log` продолжает получать строку (полная диагностика). Issue всё
> равно стоит опубликовать: апстрим-фикс (понижение уровня до debug/trace) убрал
> бы ложную тревогу у всех серверов с GTNHLib, а не только у нас.

**Заголовок:**
`TeamManager.getTeamByPlayer logs ERROR on the normal "player has no team yet" path that getOrCreateTeam takes on first login`

**Тело:**

## What happens

On a 1.7.10 server (GTNHLib 0.12.14, GTNH stack), every player's first login logs:

```
[ERROR] Unable to find team for player <uuid> (<name>)
```

Login itself succeeds and the player does get a team - the message is alarming but harmless. On a fresh server it fires for every player who ever logs in, which server owners naturally read as a data problem.

## Root cause

`ServerEventHandler.onPlayerLogin` calls `TeamManager.getOrCreateTeam(name, uuid)`, which is documented to guarantee a non-null team:

```java
public static Team getOrCreateTeam(String playerName, UUID playerUuid) {
    Team existing = getTeamByPlayer(playerUuid);
    if (existing != null) return existing;
    return createTeam(playerName, playerUuid);
}
```

But `getTeamByPlayer` is `@Nullable` by contract ("It is generally recommended to use getOrCreateTeam ... as this guarantees a non-null team!") - and yet it logs at ERROR when it returns null:

```java
PLAYER_TEAM_CACHE.remove(playerUuid);
GTNHLib.LOG.error("Unable to find team for player {} ({})", playerUuid, ServerPlayerUtils.getPlayerName(playerUuid));
return null;
```

On the first login of any player, "no team yet" is the expected state, not an error: `getOrCreateTeam` then creates the team and `TeamNetwork.sendPlayerAllTeamData` syncs it fine. A nullable query method should not log ERROR for a contractually valid null - callers that need the guarantee are told to use `getOrCreateTeam`.

## Suggested fix

Downgrade the message in `getTeamByPlayer` to `debug`/`trace` (or drop it and let callers that consider null exceptional log it themselves). One-line change; behavior stays identical.

---

## Issue 3 — GTNewHorizons/RetroFuturaBootstrap

> **Примечание (HaswellCore):** ядро теперь дедуплицирует каскад твикеров локально —
> патч `FMLTweaker.java.patch` (`injectCascadingTweak` добавляет класс в очередь
> `TweakClasses` только если его там ещё нет), поэтому три объявления MixinTweaker из
> манифестов больше не попадают в очередь тройным `add()`, и это предупреждение при
> запуске HaswellCore не возникает. Для нашего стека issue больше не требуется; текст
> ниже оставлен как валидное замечание о поведении RFB для других загрузчиков.

**Заголовок:**
`"Duplicate tweaker class" WARN fires on every repeat even though the GTNH stack intentionally declares MixinTweaker in three jars`

**Тело:**

## What happens

On a standard GTNH 1.7.10 setup (`+unimixins-all`, GTNHLib, Hodgepodge), every server start logs:

```
[WARN] Duplicate tweaker class org.spongepowered.asm.launch.MixinTweaker
[WARN] Duplicate tweaker class org.spongepowered.asm.launch.MixinTweaker
```

## Context

All three GTNH jars declare `TweakClass: org.spongepowered.asm.launch.MixinTweaker` in their manifests **by design**, so that each jar also works when installed standalone. RFB de-duplicates correctly (`Launch.java`: `dedupTweakClasses` set, one tweaker constructed, deterministic order because the `+`-prefixed unimixins jar sorts first) - the warning is the only artifact, and it repeats on every single startup for a configuration that is the intended one for the whole GTNH ecosystem.

## Suggested fix

Since de-duplication already guarantees exactly one tweaker instance, the per-repeat WARN adds no actionable information for this case. Options:

- log one INFO line listing all jars that declared the tweaker class (e.g. `Tweaker org.spongepowered.asm.launch.MixinTweaker declared by 3 jars (unimixins-all, GTNHLib, Hodgepodge); using first`), or
- downgrade repeats of the same class to `debug`, keeping a `warn` for genuinely suspicious cases (same class declared by jars with conflicting content is still fine after dedup, but a human-readable single line is better than N identical warnings).

Happy to test a patch.

---

## Issue 4 — GTNewHorizons/Hodgepodge

> **Локально исправлено (HaswellCore, v66+):** RFB-трансформер
> `HodgepodgeBukkitProbeTransformer` переписывает пробу Bukkit в конструкторе
> `HodgepodgeCore` на `null` при загрузке класса - код баннера физически
> недостижим, независимо от формулировок сообщений. `ConsoleNoiseFilter` (v65)
> оставлен как страховка уровня консоли. Issue всё равно стоит опубликовать: сам
> Hodgepodge поставляет выделенные Thermos/Bukkit-миксины, так что предупреждение
> «unsupported» противоречит его же коду; апстрим-фикс (конфиг-гейт или понижение
> уровня) убрал бы ложную тревогу у всех гидридов (Crucible, Thermos, форки).

**Заголовок:**
`Unconditional "Thermos/Bukkit detected; unsupported configuration" WARN with no way to disable it - a false alarm for a deliberate Bukkit/Forge hybrid`

**Тело:**

## What happens

On a 1.7.10 server running a Bukkit/Forge hybrid (HaswellCore, and before it Thermos / Crucible), every startup logs:

```
[WARN] ==================================================================================================
[WARN] Thermos/Bukkit detected; This is an unsupported configuration -- Things may not function properly.
[WARN] Using `org.bukkit.craftbukkit.v1_7_R4.CraftServer` for CraftServer Package. If this is not correct, please update your config file!
[WARN] ==================================================================================================
```

## Context

`HodgepodgeCore` logs this unconditionally whenever `org.bukkit.World` is on the class path:

```java
byte[] classBytes = Launch.classLoader.getClassBytes("org.bukkit.World");
if (classBytes != null) {
    Common.log.warn("Thermos/Bukkit detected; This is an unsupported configuration ...");
    Common.log.warn("Using `{}` for CraftServer Package ...", ASMConfig.thermosCraftServerClass);
}
```

For a deliberate Bukkit/Forge hybrid this is the intended configuration, not an unsupported one, and two things make the warning a false alarm:

- There is no config option to disable or downgrade it. The only Bukkit-related setting, `ASMConfig.thermosCraftServerClass`, selects the CraftServer package (it is consumed by `ThermosFurnaceSledgeHammer`), not whether to warn.
- Its default (`org.bukkit.craftbukkit.v1_7_R4.CraftServer`) is already the correct class for a 1.7.10 hybrid, so the "please update your config file!" advice is misleading - there is nothing to update, and the class shown is the one actually in use.

## Suggested fix

- add a config (e.g. `ASMConfig.warnOnBukkitDetected`, defaulting to `true` for backwards compatibility) to gate the warning, or
- only warn when `ASMConfig.thermosCraftServerClass` does NOT match the CraftServer class actually in use (i.e. the admin has not acknowledged the hybrid), or
- downgrade the message to `debug`/`info`, since a correctly-configured hybrid is a supported setup.

Happy to test a patch.

---

## Ревю открытых PR апстрима (CrucibleMC/Crucible)

Отдельный трек, к текстам issue ниже не относится: четыре открытых PR
[CrucibleMC/Crucible](https://github.com/CrucibleMC/Crucible/pulls) разобраны в
[upstream-crucible-prs.ru.md](upstream-crucible-prs.ru.md) - что взято в HaswellCore (PR #193,
релиз v68), что отложено (PR #215 и PR #166, с причинами и рецептами) и что отклонено
(PR #192 - он удаляет наш `TerminalTransformer`-патч с исключением `net/md_5/specialsource`).
