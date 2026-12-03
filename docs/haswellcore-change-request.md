# Задача для агента ядра HaswellCore

**Репозиторий:** `Max-Haswell/Crucible-Haswell`
**Ветка:** `arena/26aeb1cc-crucible-haswell` (проверено на HEAD `de2cfd7`)
**Контекст:** мод EventHelper (форк `Max-Haswell/EventHelper`, ветка `1.7.10`) служит прослойкой между Forge-модами и Bukkit-плагинами приватов. Часть его проблем вызвана дефектами самого ядра — их нужно чинить здесь, а не в моде.

## Как вносить правки (рабочий процесс этого репозитория)

* Классы Minecraft/Forge/Bukkit правятся **через патчи**, а не напрямую:
  1. `./gradlew setupHaswellCore` — разворачивает рабочее дерево исходников;
  2. правки в сгенерированных исходниках (`src-work/minecraft`);
  3. `./gradlew genPatches` — обновляет файлы в `patches/…`;
  4. `./gradlew buildPackages` — сборка, результат в `build/distributions`.
* Собственные новые классы ядра — в `src/main/java/io/github/haswellcore/…` (обычные файлы, не патчи).
* Каталоги `forge/src`, `bukkit/src` — это **базовые** исходники (аналог `src-base`), их не редактировать.
* Требуется **Java 8 JDK** для сборки; рантайм поддерживает Java 8–21. Синтаксис — только Java 8.
* Публичные сигнатуры не ломать: моды и плагины скомпилированы против них. Новые возможности — перегрузками, default-методами, новыми классами.
* Каждый пункт ниже — отдельный коммит с понятным сообщением; в описании указывать ID (`HC-01` и т. д.).

---

## P0 — критично

### HC-01. `FakePlayerFactory.get()` — общий фейк на все миры, линейный поиск, `null` и профиль без UUID

**Файл:** `patches/net/minecraftforge/common/util/FakePlayerFactory.java.patch`

**Что сейчас:**
* кэш ищет фейка **линейным перебором по имени**: `for (Map.Entry<GameProfile, FakePlayer> mapEntry : fakePlayers.entrySet()) if (gameprofile.getName().equals(username.getName())) return mapEntry.getValue();` — O(N) на каждый вызов, а моды зовут это на каждую операцию;
* один экземпляр `FakePlayer` на весь сервер: он навсегда привязан к миру, где создан впервые, поэтому моды вынуждены мутировать `fake.worldObj` (гонки между измерениями);
* `if (username == null || username.getName() == null) return null;` — вызывающий код в модах не ожидает `null` и падает с NPE;
* при `username.getId() == null` создаётся `new FakePlayer(world, username)` со **старым** профилем, а в карту кладётся **новый** профиль со случайным UUID. Итог: у фейка `getUniqueID()` = `null`, а поиск `fakePlayers.get(originalProfile)` (его использует `CraftOfflinePlayer.getPlayer()`, строка 147) никогда не находит запись.

**Что сделать:**
1. Кэш по паре **(мир, профиль)**: `Map<Integer, Map<String, FakePlayer>>` по `world.provider.dimensionId` + имя профиля (или UUID, если он есть). Поиск — O(1).
2. Профиль с `null`-UUID нормализовать **до** создания фейка и передавать в конструктор уже нормализованный профиль:
   ```java
   GameProfile profile = username.getId() == null
           ? new GameProfile(UUID.nameUUIDFromBytes(("FakePlayer:" + username.getName()).getBytes(StandardCharsets.UTF_8)), username.getName())
           : username;
   FakePlayer fake = new FakePlayer(world, profile);
   ```
   UUID делать **детерминированным** (из имени), а не случайным — иначе после перезапуска меняются владельцы в NBT.
3. Для валидного имени никогда не возвращать `null`; `null` допустим только при `username == null || name == null`, и это должно быть отражено в javadoc.
4. Сохранить старую сигнатуру `get(WorldServer, GameProfile)` и поведение «один фейк на профиль» **в пределах мира**.
5. Поле `fakePlayers` оставить `public` для совместимости (его читает `CraftOfflinePlayer`), но сделать потокобезопасным (`ConcurrentHashMap`) и добавить нормальный аксессор `getFakePlayers()`.
6. Добавить `public static FakePlayer getOrCreate(WorldServer world, String name)` — удобная точка входа для модов.

**Зачем:** устраняет гонки при проверке приватов в разных измерениях, NPE в модах, «потерянные» UUID фейков и линейный поиск в горячем пути.

**Проверка:** мод, работающий одновременно в `world` и `DIM-1`, получает **разные** экземпляры фейков с корректными `worldObj` и непустым `getUniqueID()`; `CraftOfflinePlayer.getPlayer()` находит фейк по профилю.

---

### HC-02. `FakePlayerFactory.unloadWorld()` нигде не вызывается — утечка миров

**Файлы:** `src/main/java/org/bukkit/craftbukkit/v1_7_R4/CraftServer.java` (метод `unloadWorld(World, boolean)`, ~строка 995), `patches/net/minecraftforge/common/util/FakePlayerFactory.java.patch`

**Что сейчас:** в базовом Forge есть `FakePlayerFactory.unloadWorld(WorldServer)`, который чистит кэш по миру, но **во всём репозитории нет ни одного его вызова** (проверено grep). При этом Cauldron-патч `DimensionManager.unloadWorlds` перенаправил выгрузку в `CraftServer.unloadWorld(...)`, где очистка фейков не делается. Каждый фейк держит ссылку на `WorldServer` → выгруженные измерения (Mystcraft, карманные миры, временные миры модов) остаются в памяти навсегда.

**Что сделать:** в `CraftServer.unloadWorld(World, boolean)` сразу после `MinecraftForge.EVENT_BUS.post(new WorldEvent.Unload(handle));` добавить:
```java
net.minecraftforge.common.util.FakePlayerFactory.unloadWorld(handle); // HaswellCore - release fake players holding this world
```
После HC-01 метод `unloadWorld` должен удалять бакет целиком по `dimensionId`, а не перебором.

**Зачем:** снимает утечку памяти при выгрузке измерений — на модпаках с динамическими мирами это десятки-сотни мегабайт.

**Проверка:** создать и выгрузить измерение мода, снять heap dump — `WorldServer` выгруженного мира не должен удерживаться через `FakePlayerFactory`.

---

### HC-03. `ExplosionEvent` — статический мутабельный фейк и профиль с `null` UUID

**Файл:** `patches/net/minecraftforge/event/world/ExplosionEvent.java.patch`

**Что сейчас:**
```java
public static FakePlayer exploder_fake = null;
public static final GameProfile exploder_profile = new GameProfile(null, "[Explosive]");

public ExplosionEvent(World world, Explosion explosion)
{
    if (exploder_fake == null || !exploder_fake.worldObj.equals(world))
        exploder_fake = FakePlayerFactory.get((WorldServer) world, exploder_profile);
    ...
}
```
* поле `static` и перезаписывается при каждом взрыве в другом мире — два взрыва в разных измерениях в одном тике дерутся за один объект;
* профиль создан с `null` UUID → попадает ровно в дефектный путь HC-01;
* сам код — это уже workaround проблемы HC-01 (ядро вынуждено проверять `worldObj` руками).

**Что сделать:** после HC-01 убрать ручную проверку мира и получать фейка напрямую:
```java
FakePlayer fake = FakePlayerFactory.get((WorldServer) world, exploder_profile);
```
Поле `exploder_fake` оставить (публичное, используется модами), но помечать `@Deprecated` и не полагаться на него внутри ядра; `exploder_profile` создать с детерминированным UUID. Использование внутри конструктора — только через локальную переменную.

**Зачем:** корректные Bukkit-события `ExplosionPrimeEvent` для взрывов модов в любом измерении, отсутствие гонок.

---

## P1 — важно

### HC-04. `RegisteredListener.callEvent()` не проверяет, включён ли плагин

**Файл:** `patches/org/bukkit/plugin/RegisteredListener.java.patch` (базовый файл — `bukkit/src/main/java/org/bukkit/plugin/RegisteredListener.java:56`)

**Что сейчас:** метод проверяет только `ignoreCancelled` и сразу зовёт executor. Штатный путь Bukkit безопасен (слушатели снимаются при выключении), но моды, которые держат свой список слушателей (EventHelper так и делает), продолжают звать обработчики **выключенного** плагина после `/reload` — неверные решения о защите плюс удержание старого класслоадера.

**Что сделать:**
```java
public void callEvent(final Event event) throws EventException {
    if (!this.plugin.isEnabled()) return;   // HaswellCore - stale listener guard
    if (event instanceof Cancellable && ((Cancellable) event).isCancelled() && isIgnoringCancelled()) return;
    executor.execute(listener, event);
}
```

**Риск:** минимальный — в нормальном пути Bukkit слушатели выключенных плагинов и так не вызываются.

**Проверка:** `/reload`, затем работа мода — исключения из старых обработчиков не появляются, старый `PluginClassLoader` собирается GC.

---

### HC-05. Стабильный мост Forge → Bukkit в `HaswellCoreAPI`

**Файл:** `src/main/java/io/github/haswellcore/api/HaswellCoreAPI.java`

**Что сейчас:** в ядре есть патч `World#getWorld()` (`patches/net/minecraft/world/World.java.patch:255`) и `World#getServer()` (строка 260), но мод, скомпилированный против чистого Forge, не может их вызвать напрямую и вынужден искать методы рефлексией. Именно так делает EventHelper — и его реализация ищет мир по имени (`Bukkit.getWorld(world.getWorldInfo().getWorldName())`), что ломается при `useWorldRealNames=false` и кастомных измерениях.

**Что сделать:** добавить в `HaswellCoreAPI` статические методы-мосты:
```java
public static org.bukkit.World toBukkitWorld(net.minecraft.world.World world);      // world.getWorld(), null-safe
public static org.bukkit.entity.Entity toBukkitEntity(net.minecraft.entity.Entity entity);
public static org.bukkit.entity.Player toBukkitPlayer(net.minecraft.entity.player.EntityPlayer player);
public static org.bukkit.inventory.ItemStack toBukkitItemStack(net.minecraft.item.ItemStack stack); // asCraftMirror
public static boolean isPrimaryThread();
```
Все — `null`-безопасные, без исключений, с javadoc. Это публичный контракт для модов; менять его потом нельзя.

**Зачем:** моды перестают заниматься рефлексией (которая ломается на Java 9+), исчезает целый класс ошибок «мир определён неверно».

**Проверка:** на сервере с `useWorldRealNames: false` и миром `DIM-1` метод возвращает корректный `CraftWorld`.

---

### HC-06. Довести до ума мод-плагины (`injectModPlugin`)

**Файлы:** `patches/org/bukkit/plugin/SimplePluginManager.java.patch` (~строка 70), `src/main/java/io/github/haswellcore/api/HaswellCoreAPI.java:47`

**Что сейчас:**
```java
public synchronized Plugin injectModPlugin(Plugin plugin) {
    if (plugin != null && plugin.getDescription() != null) {
        plugins.add(plugin);
        lookupNames.put(plugin.getDescription().getName(), plugin);
    }
    return plugin;
}
```
Не проверяется дубликат имени, нет обратной операции, не обновляется список загрузчиков, а `HaswellCoreAPI.registerModPlugin` сразу зовёт `pm.enablePlugin(plugin)`, который требует от мода корректный `getPluginLoader()` — готовой базы для этого в ядре нет, поэтому моды API не используют.

**Что сделать:**
1. В `SimplePluginManager`: проверка дубликата, метод `uninjectModPlugin(Plugin)` (снимает регистрацию и слушатели), потокобезопасность.
2. Новый класс `io.github.haswellcore.api.HaswellCoreModPlugin` — готовая реализация `Plugin` + внутренний `PluginLoader`-заглушка: мод наследуется, переопределяет `onEnable`/`onDisable`, получает работающий `registerEvents`, `getConfig`, `getLogger`, видимость в `/plugins` и корректный жизненный цикл.
3. В `HaswellCoreAPI.registerModPlugin` — идемпотентность и понятная ошибка при повторной регистрации.

**Зачем:** EventHelper (и любой мод) сможет слушать `PluginEnableEvent`/`PluginDisableEvent` и корректно сбрасывать кэши вместо разового снимка слушателей на старте сервера; появляется нормальный способ перезагрузки конфигурации мода.

**Проверка:** тестовый мод-плагин регистрируется, виден в `/plugins`, получает события включения/выключения плагинов, после `uninjectModPlugin` исчезает и не течёт.

---

### HC-07. Диагностика вызова Bukkit-событий не из главного потока

**Файл:** `patches/org/bukkit/plugin/SimplePluginManager.java.patch` (метод `fireEvent`)

**Что сейчас:** моды 1.7.10 регулярно зовут Bukkit-события из своих рабочих потоков. Bukkit молча создаёт событие с `isAsync = true`, плагины приватов лезут в свои несинхронизированные кэши → `ConcurrentModificationException`, порча состояния, случайные «разрешено». Диагностика отсутствует: в логе нет ничего, что укажет на мод-виновник.

**Что сделать:** в `fireEvent` при `!event.isAsynchronous() && !Bukkit.isPrimaryThread()` писать **троттлированное** предупреждение (не чаще раза в N секунд на класс события) с именем потока и коротким стеком вызывающего; поведение не менять, только диагностика. Управление — флаг в `HaswellCoreConfigs` (например `haswellcore.events.warnAsyncCalls`, по умолчанию `true`).

**Зачем:** позволяет быстро находить моды, которые ломают приваты, вместо гадания.

---

### HC-08. Пометка «синтетических» событий, чтобы не засорять Timings

**Файлы:** `patches/org/bukkit/event/Event.java.patch` (новый), `src/main/java/co/aikar/timings/TimedEventExecutor.java`, `src/main/java/io/github/haswellcore/api/HaswellCoreAPI.java`

**Что сейчас:** мод-прослойки создают фиктивные `BlockBreakEvent`/`PlayerInteractEvent` только чтобы спросить «можно ли». Они проходят через обычный `TimedEventExecutor` и попадают в Timings приват-плагина как настоящие события. На модпаке это десятки тысяч фиктивных событий в секунду — отчёт Timings по WorldGuard становится бесполезным.

**Что сделать:**
1. В `org.bukkit.event.Event` добавить поле и методы `public boolean isSynthetic()` / `public void setSynthetic(boolean)` (по умолчанию `false`).
2. В `HaswellCoreAPI` — хелпер `callSyntheticEvent(Event)`, который ставит пометку и вызывает событие.
3. В `TimedEventExecutor.execute` для синтетических событий использовать отдельную секцию Timings (`"Event (synthetic): …"`) либо не измерять их вовсе (управляется конфигом).

**Зачем:** честные профили плагинов + моды получают официальный способ отличить «проверку» от реального действия (антивижи, логгеры могут игнорировать проверки).

**Обратно совместимо:** новое поле, старое поведение по умолчанию не меняется.

---

## P2 — по желанию

### HC-09. Дешёвая фильтрация слушателей по типу события

**Файл:** `patches/org/bukkit/plugin/RegisteredListener.java.patch`

Сейчас тип события проверяется только внутри executor'а (`JavaPluginLoader.java:289`: `if (!eventClass.isAssignableFrom(event.getClass())) return;`). Внешний вызывающий (мод), перебирающий слушателей, платит за вызов каждого. Добавить в `RegisteredListener` поле `Class<? extends Event> eventClass` (заполняется при регистрации, может быть `null` для ручных регистраций) и метод `public boolean accepts(Event event)`. Это позволяет модам фильтровать бесплатно, не полагаясь на внутренности executor'а.

### HC-10. Единый API проверок привата в ядре (крупная задача, отдельным этапом)

Новый класс `io.github.haswellcore.api.HaswellCoreProtection`:
```java
public static boolean canBreak(EntityPlayer player, World world, int x, int y, int z);
public static boolean canPlace(EntityPlayer player, World world, int x, int y, int z);
public static boolean canInteract(EntityPlayer player, World world, int x, int y, int z);
public static boolean canDamage(Entity attacker, Entity victim);
```
Реализация — в ядре, с прямым доступом к WG/GPP (без Bukkit-событий в горячем пути), кэшем результатов на **один тик** и инвалидацией при изменении регионов. EventHelper тогда становится тонким адаптером к этому API, а моды получают стабильный контракт, не зависящий от набора плагинов.
Делать **после** HC-01…HC-08; кэш по умолчанию выключен, включается конфигом.

**Решение владельца (2026-12-03):** GriefPreventionPlus 13.3 **вне области задачи** — плагин не устанавливается, его исходники не изучались. HC-10 реализуется **только для WorldGuard 6.1** (ветка 6.x, snapshot `d3ecbcb18a`, 2015-02-28): проверка идёт через внутренние события WG (`com.sk89q.worldguard.bukkit.event.*`) в обход `callEvent`, только рефлексией, без compile-зависимостей ядра от WG. API по умолчанию **выключен** (`haswell.protection.enabled=false`); без WorldGuard или при сбое моста все проверки возвращают «разрешено» (fail-open, одно предупреждение в лог). Кэш на один тик — `haswell.protection.cache=false` по умолчанию; TTL в один тик ограничивает устаревание по построению, поэтому отдельная инвалидация при изменении регионов не нужна.

---

## Порядок и приёмка

1. **Первый этап:** HC-01, HC-02, HC-03 (одна тема — fake players, чинить вместе).
2. **Второй этап:** HC-04, HC-05, HC-07.
3. **Третий этап:** HC-06, HC-08.
4. **Отдельно:** HC-09, HC-10.

Общие критерии приёмки:
* `./gradlew setupHaswellCore && ./gradlew genPatches && ./gradlew buildPackages` проходят;
* `patches/…` обновлены и содержат только относящиеся к задаче изменения (без шума форматирования);
* сервер стартует на Java 8 и на Java 21, плагины WorldGuard 6.1 и GriefPreventionPlus 13.3 загружаются;
* старые публичные сигнатуры сохранены;
* ни один пункт не меняет поведение по умолчанию там, где это не оговорено явно.
