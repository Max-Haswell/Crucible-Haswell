# Ревю открытых PR CrucibleMC/Crucible (декабрь 2026)

Инженерный рекорд: что было проверено в четырёх открытых PR репозитория
[CrucibleMC/Crucible](https://github.com/CrucibleMC/Crucible/pulls) (нашего апстрим-сиблинга,
все четыре цельчатся в `staging`), что из этого взято в HaswellCore, а что осознанно отложено —
и почему. Документ написан по состоянию на v68; выводы сделаны по чтению diff'ов и сверке с
нашим деревом, ничего не запускалось.

| PR | Автор | Что делает | Размер | Состояние | Решение |
|---|---|---|---|---|---|
| [#193](https://github.com/CrucibleMC/Crucible/pull/193) | GribanovIvan | Java 24/25: пересчёт устаревших StackMapTable + JEP 486 | +414/−4, 6 файлов, 4 коммита | dirty | **взято** (v68), с изменениями |
| [#215](https://github.com/CrucibleMC/Crucible/pull/215) | EverNife | `chunksToUnload` снова типизируется как `Set` | +132/−37, 5 файлов, 1 коммит | clean | **отложено**: баг в адаптере + нет подтверждения нужды |
| [#166](https://github.com/CrucibleMC/Crucible/pull/166) | gravit0 | свойство `tick-distance` для радиуса случайных тиков | +7/−1, 2 файла, 1 коммит | clean | **отложено**: изменение геймплея, по умолчанию no-op |
| [#192](https://github.com/CrucibleMC/Crucible/pull/192) | gravit0 | сборка на Java 21 | +453/−36, 8 файлов, 3 коммита | dirty | **отклонено** |

---

## #193 — взято, но не как есть

**Что чинит.** Проход Mixin/unimixins с только `COMPUTE_MAXS` оставляет устаревшие StackMapTable,
split-верификатор отвергает класс → `VerifyError: Expecting a stackmap frame at branch target N`.
Типичный случай — `ChunkProviderServer.func_73153_a`, который Dynmap рефлексивно обходит по полям
в `postInit`: сервер падает до `Done`. Автор проверил на ~62-модовом GTNH-паке на GraalVM 25 с
включённым верификатором. На Java 8 не проявляется (верификатор откатывается к type-inference).

**Почему это наша зона.** Наш собственный `Lwjgl3ifyGlue.checkJava()` печатает
«HaswellCore now supports Java 8-21», а критерии приёмки в
[haswellcore-change-request.md](haswellcore-change-request.md) требуют «сервер стартует на Java 8
и на Java 21». Значит Java 17/21 — поддерживаемая конфигурация, и этот класс креша наш.

**Как перенесено (v68).**

* новые `src/main/java/io/github/haswellcore/asm/AsmFrameSafetyTransformer.java` (143 строки) и
  `SafeAsmClassWriter.java` (240 строк) — package `io.github.crucible.asm` → `io.github.haswellcore.asm`,
  `CrucibleConfigs` → `HaswellCoreConfigs`, префикс системных свойств `crucible.frameSafety.*` →
  `haswellcore.frameSafety.*`;
* два ключа в `HaswellCoreConfigs`: `haswell_asm_frameSafety` (→ `haswell.asm.frameSafety`,
  **по умолчанию `false`**) и `haswell_asm_frameSafetyScope` (→ `haswell.asm.frameSafetyScope`,
  по умолчанию `net.minecraft.`); русские описания добавлены в
  `src/main/resources/assets/haswellcore/lang/comments.properties` как `comment.169` / `comment.170`
  (перевод ищется по точному тексту `comment.N.src`, поэтому позиция вставки в конфиге не важна);
* регистрация в `HaswellCoremodHook.registerFrameSafetyTransformer()` — **последним** в цепочке,
  под флагом и только на Java 9+ (`isJava9OrNewer()` по `java.specification.version`).

**Три отличия от апстрима (осознанные).**

1. По умолчанию `false` + отказ на Java 8. У апстрима `crucible_asm_frameSafety = true` без гейта
   по версии JVM: на Java 8 это заставляло бы пересчитывать фреймы там, где в этом нет нужды,
   и только тратило время старта. Наше правило приёмки — не менять поведение по умолчанию.
2. **Механизм перестановки списка трансформеров — апстримный, дословно** (copy-and-swap через
   `Field.set`). Первая версия портирования переставляла элемент на месте (`remove(this); add(this);`)
   - это откатано. Перестановка выполняется изнутри `transform()`, пока `LaunchClassLoader` сам
   итерирует список, поэтому мутация на месте дала бы `ConcurrentModificationException` в цикле
   загрузчика (гарантированное падение при первой же загрузке класса, а не редкая гонка) либо
   двойной прогон части трансформеров при цикле по индексам. Цена апстримного варианта: если внутри
   лежит `CopyOnWriteArrayList`, его заменит обычный `ArrayList` - приемлемо, потому что
   трансформеры регистрируются почти исключительно на стадии загрузки.
   Подробности - [asm-frame-safety.ru.md](asm-frame-safety.ru.md).
3. `-Dhaswellcore.frameSafety.scope=...` реально работает: у апстрима этот флаг только заявлен в
   описании PR, но не реализован — область видимости читалась только из конфига.

Плюс мелочь переносимости: дампы отладки пишутся в `java.io.tmpdir`, а не в захардкоженный `/tmp`
(наши серверы работают и на Windows — в логе пользователя `Windows Server 2025`).

**Что не проверено.** В песочнице агента нет ни одного JDK (`java` отсутствует), поэтому
компиляция проверяется только CI (JDK 8), а рантайм на современных JDK — нет. Код перенесён
faithfully; любое «улучшение» здесь было бы непроверяемым. Подробности и инструкция —
в [asm-frame-safety.ru.md](asm-frame-safety.ru.md).

**Не переносили намеренно:** изменение `java9args.txt` (удаление `-Djava.security.manager=allow`)
и catch `UnsupportedOperationException` в `FMLTweaker` по JEP 486. У нас `FMLTweaker`
вызывает `System.setSecurityManager(sm)` и ловит только `SecurityException`
(`patches/cpw/mods/fml/common/launcher/FMLTweaker.java.patch`), а флаг стоит в первой строке
нашего `java9args.txt` — то есть на JDK 18+ мы уже защищены. Убирать флаг можно только вместе
с catch, иначе FMLTweaker сломается; выгоды нет, риск есть.

---

## #215 — отложено: идея верная, реализация сломана в главной половине

**Что чинит (реально и у нас тоже).** Crucible объявил поле очереди выгрузки как `LongHashSet`.
В нашем дереве ровно то же: `patches/net/minecraft/world/gen/ChunkProviderServer.java.patch:79` —
`public LongHashSet chunksToUnload = new LongHashSet();`. Причём `LongHashSet` **вовсе не реализует
`java.util.Set`** (`src/main/java/org/bukkit/craftbukkit/v1_7_R4/util/LongHashSet.java:24` —
`public class LongHashSet {`), то есть:

* любой мод, приводящий поле к `Set`, получает `ClassCastException`;
* любой `@Shadow` с дескриптором `Ljava/util/Set;` не резолвится →
  `InvalidMixinException: @Shadow field field_73248_b was not located` (issue #189, мод Lumi).

**Почему не взяли.** В `ChunkKeySet` апстрима метод `toLongHash` считает ключ неверно:

```java
private static long toLongHash(long vanillaKey) {
    return LongHash.toLong((int) vanillaKey, (int) (vanillaKey >> 32));
}
```

Наш `LongHash.toLong(msw,lsw) = ((long)msw << 32) + lsw - Integer.MIN_VALUE`, и `LongHashSet.add(x,z)`
кладёт `toLong(x,z)` (`LongHashSet.java:81-83`). Ванильный ключ упакован иначе —
`ChunkCoordIntPair.chunkXZ2Int(x,z) = (x<0?0x80000000:0) | (x&0x7FFF)<<16 | (z<0?0x8000:0) | (z&0x7FFF)`
(сверено по зеркалу исходников 1.7.3). Для x=5, z=7:

* правильно: `toLong(5,7)` = `0x0000000580000007`;
* даёт PR: `toLong(0x00050007, 0)` = `0x0005000780000000`.

То есть `add(Long)`, `contains(Object)`, `remove(Object)` живут в **другом** пространстве ключей,
чем `add(int,int)` / `contains(int,int)` / `popFirst()` / `iterator()`. А это ровно тот `Set`-API,
которым и пользуются моды, ради которых PR и пишется: ложное «чанта не в очереди», молча
несработавший `remove`, мусорные координаты из `iterator()`. Корректно было бы

```java
LongHash.toLong((int) (vanillaKey >> 16), (short) vanillaKey)
```

Дополнительная шероховатость API: `popFirst()` возвращает LongHash-кодированный long, а
`iterator()` — ванильный ключ; два «достать ключ» с разной кодировкой.

**Почему именно отложено, а не «взято с фиксом».**

1. В логе пользователя (v66, 18 модов, Hodgepodge+GTNHLib+EventHelper, Java 1.8.0_504,
   `Done (1,555s)`) — ноль вхождений `field_73248_b`, `InvalidMixinException`, `chunksToUnload`.
   То есть сейчас это не стреляет.
2. Наши собственные вызовы используют только `(int,int)`-перегрузки (строки
   `chunksToUnload.add(Long.valueOf(chunkXZ2Int(...)))` у нас удалены патчем), поэтому баг
   задел бы только сторонние моды — а их в тестовом паке нет.
3. Правильный `toLongHash` пришлось бы писать самим, в пути выгрузки чанков, который здесь
   нечем протестировать. Регрессия в этом пути = утечки чанков или повреждение мира.
   Это худшее соотношение «польза/риск» из всех четырёх PR.

**Что сделать, если потребуется.** Переносить структуру (`ChunkKeySet` + алиас
`public Set chunksToUnload`), но с исправленным `toLongHash`, и обязательно тестом на round-trip:
`add(int,int)` → `iterator()`/`contains(Object)` → `add(Long)` → `contains(Object)`/`popFirst()`.
Порт задевает три патч-файла (`ChunkProviderServer`, `WorldServer`, `CauldronHooks`/`CraftWorld` —
у нас последние два лежат полными исходниками в `src/main/java/`), причём в тех же hunk'ах у нас
есть Thermos/KC-код (`loadedChunkHashMap_KC`, `rawThermos()`), которого у апстрима нет.
Повод для возврата к теме: в логе появляется `InvalidMixinException ... field_73248_b`.

---

## #166 — отложено: технически чисто, но это изменение геймплея

`SpigotWorldConfig` получает `tickDistance` (`getInt("tick-distance", Bukkit.getViewDistance())`),
а в `World.setActivePlayerChunksAndCheckLight()` строка `int randRange = this.func_152379_p();`
становится `Math.min(this.getSpigotConfig().tickDistance, this.func_152379_p())`.

`randRange` у нас — радиус **случайных дополнительных тиков чанков** сверх `chunks-per-tick`
(`patches/net/minecraft/world/World.java.patch:1443-1444`: `dx/dz = ±rand.nextInt(randRange)`).
Сейчас (Cauldron) он равен view-distance; с PR равен tick-distance.

Ложится на нас дословно: `World.java.patch:1411` — та же строка и тот же контекст на 7 строк;
`SpigotWorldConfig.java:26` и `:146-148` — ровно там, где ждут хунки; `init()` (:69) вызывает
`SpigotConfig.readConfig(...)` рефлексивно, поэтому новый приватный сеттер подхватится сам.

Совместимость: если в конфиге пака нет `tick-distance`, дефолт = view-distance →
`min(vd,vd)` = сегодняшнее поведение. Меняется только там, где ключ задан **явно** — а дефолтный
spigot.yml Spigot несёт `tick-distance: 4`, и многие шаблоны GTNH его наследуют. Тогда радиус
случайных тиков просядет с view-distance до tick-distance: трава/кража/рандом-тики некоторых блоков
и любого мода, полагающегося на рандом-тики, в чанках между tick-distance и view-distance
замедлятся. Сам автор помечает PR как WIP («нужно extensive testing»).

Решение: не брать, пока нет конкретной жалобы на TPS/лишние загрузки чанков. Если брать —
отдельным релизом и с двукратной проверкой: без `tick-distance` (доказать no-op) и с ним
(доказать эффект).

---

## #192 — отклонено: сборка на Java 21

Только build-сторона: workflow, `build.gradle.kts`, `buildSrc/*`, новый `ModernGenBinaryPatchesTask`
(+285), стаб `java/util/jar/Pack200.java` (+285, для удалённого в JDK 14 Pack200) —
**и удаление `patches/cpw/mods/fml/common/asm/transformers/TerminalTransformer.java.patch`**.

Автор сам пишет: «Code made with AI, testing and suggestions are welcome». `mergeable: dirty`.

Удаление — красный флаг. Наш `TerminalTransformer.java.patch` **байт-в-байт идентичен**
апстримскому (сверено `diff`-ом с `ref=staging`), так что своего мы не потеряем. Но в этом патче
поверх подъёма ASM5→ASM9 лежит наше исключение `clsName.startsWith("net/md_5/specialsource")` —
SpecialSource-классы вообще не трогаются терминальным трансформером. SpecialSource у нас в
рантаймовом пути (мы сознательно держим shim `thermos.ThermosRemapper`). Удаление патча вернёт
ASM5-обход SpecialSource — это изменение рантайм-поведения, замаскированное под билд-твик.

Пользы сейчас нет: CI собирает на JDK 8, пользователям для MC 1.7.10 Java 8 подходит
(лаунчер 5.6.0+ требует Java 17 только для себя — [gravitlauncher.ru.md](gravitlauncher.ru.md)).
Возвращаться к теме только если решим переводить сборку на Java 21 — и тогда удаление
TerminalTransformer-патча никогда без возврата исключения specialsource.

---

## Что НЕ являлось багами (чтобы не искали заново)

* Тройное `Installing/Constructing tweaker ...FMLInjectionAndSortingTweaker` — ванильный Forge:
  `CoreModManager.injectCoreModTweaks` буквально комментирует «Add the sorting tweaker first -
  it'll appear twice in the list» (`forge/fml/.../relauncher/CoreModManager.java:578-588`).
* `Loading tweaker MixinTweaker from ...` трижды — манифестная разведка LaunchWrapper.
* `Thermos detected, applying command wrapper` — намеренный brigadier-wrapper GTNHLib;
  мы сознательно сохраняем shim `thermos.ThermosRemapper`.