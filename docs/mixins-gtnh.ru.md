# Моды на UniMixins (GTNH-стек) на HaswellCore: UniMixins, GTNHLib, Hodgepodge

Английская версия: [mixins-gtnh.md](mixins-gtnh.md).

HaswellCore не вмешивается в mixin-стек: ядро не добавляет исключений загрузчика для
`org.spongepowered.asm.*`, не трогает цепочку твикеров FML и не фильтрует список модов.
Поэтому GTNH-моды запускаются на ядре так же, как на ванильной Forge 1614. Ниже — правила
установки, которые действительно влияют на работоспособность, и что смотреть в логе.

## Правила установки (важнее всего)

1. **`+unimixins-all-1.7.10-0.3.2.jar` кладите в `mods/` под именем, которое начинается
   с `+`.** Сам UniMixins требует, чтобы его jar встречался в алфавитной сортировке
   первым (моды с mixin не должны обнаруживаться позже загрузчика). Если после переименования
   jar что-то сломалось — префикс можно заменить на `!`.
   **Если сервер запускается через ServerWrapper (GravitLauncher) и плюс слетает:** имена
   файлов в `libraries/`/`mods/` обходят `UnsafeFilenameComparator`, и тогда UniMixins
   может обнаружиться позже мода с mixin — переименуйте jar в `!unimixins-all-1.7.10-0.3.2.jar`
   (восклицательный знак сортируется раньше всех).
2. **Не кладите рядом другие загрузчики mixin**: отдельные `gtnhmixins`, `spongemixins`,
   `mixinbooterlegacy`, `grimoire`, `gasstation` вместе с `unimixins-all` дают дубликаты
   mod-источников и краш при старте. `unimixins-all` уже содержит их внутри.
3. **Hodgepodge, Angelica, ArchaicFix и прочие GTNH-моды зависят от UniMixins** — им нужен
   именно `unimixins-all` (или набор модулей), а не отдельный старый загрузчик.
   Hodgepodge 2.7.x официально требует UniMixins 0.1.14+ и GTNHLib 0.2.2+; версия 0.3.2
   перекрывает оба требования.
4. **GTNHLib 0.12.13** — обычная библиотека-мод; ставится в `mods/` вместе с остальными,
   отдельной настройки не требует. Держите его и UniMixins из одного поколения сборок
   (0.3.2 ↔ 0.12.x), как в GTNH-пакетах.
5. Клиентская часть: если у мода есть клиентская сторона (Angelica и т.п.), на клиенте
   должна быть та же пара `+unimixins-all` + мод; иначе FML честно кикнет на handshake
   (строка «Client attempting to join with N mods» показывает только число модов —
   полный список клиентских модов включается в `HaswellCore.yml`:
   `thermos.logging.clientModList: true`).
6. **lwjgl3ify на выделенном сервере не нужен и не должен лежать в `mods/`** — это
   клиентская прослойка (Java 17 + LWJGL 3). HaswellCore подхватывает его рефлексивно,
   только если мод реально присутствует; на сервере его отсутствие — норма, а не ошибка.

## Что смотреть в логе при первом запуске с этими модами

* `Forge Mod Loader определил N модов для загрузки` — N вырос на UniMixins (он отдаёт
  несколько mod-источников: `unimixins`, `unimixins-mixin`, `unimixins-compat`,
  `mixingasm`, `spongemixins`, `mixinbooterlegacy`, `gtnhmixins`, `mixinextras`);
* отсутствие `Duplicate mods` / `Failed to discover` — если появились, рядом лежит
  второй mixin-загрузчик (правило 2);
* отсутствие строк про `org.spongepowered.asm` в блоках загрузчика HaswellCore — ядро их
  не трогает;
* отсутствие «Attempted to load class … for invalid side SERVER» (SideTransformer) — это
  классический краш «клиентского» кода мода на выделенном сервере; Hodgepodge его не
  даёт (он server-safe), а вот случайный клиентский мод из `mods/` — даёт. Виновника
  ищите по стектрейсу, а не по имени обфусцированного класса;
* вход игрока: блок LoaderFix молчит (по умолчанию, строка «LoaderFix: …» появляется
  только при видимых признаках Gravit-инсталляции — при ServerWrapper она есть и это
  штатно; на вход игрока не влияет);
* твикеры UniMixins/Hodgepodge стартуют в общем порядке FML — ядро твикер-цепочку
  не фильтрует, lwjgl3ify-трансформеры (com.sun/javax/…) включаются только при наличии
  самого lwjgl3ify.

## Что ядро делает и чего не делает

* Исключения загрузчика HaswellCore касаются только `pro.gravit.*` и
  `org.apache.logging.log4j.*` — mixin-классы трансформируются штатно;
* цепочка твикеров FML (`ServerLaunchWrapper`) не фильтруется: твикеры UniMixins и
  coremod'ы идут в общем порядке;
* `HaswellCoreProtection` (API зондов WorldGuard) выключен по умолчанию и к mixin-стеку
  отношения не имеет;
* если mod-модуль использует mixin-форк SpongePowered/Fabric/GTNH **без** модуля
  `compat` UniMixins, Forge может не обнаружить его — тогда по документации UniMixins
  нужен флаг `-Dunimixins.compat.hackClasspathModDiscovery=true`; на связке
  `+unimixins-all` + GTNH-моды это обычно не требуется.