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
2. **Не кладите рядом другие загрузчики mixin**: отдельные `gtnhmixins`, `spongemixins`,
   `mixinbooterlegacy`, `grimoire`, `gasstation` вместе с `unimixins-all` дают дубликаты
   mod-источников и краш при старте. `unimixins-all` уже содержит их внутри.
3. **Hodgepodge, Angelica, ArchaicFix и прочие GTNH-моды зависят от UniMixins** — им нужен
   именно `unimixins-all` (или набор модулей), а не отдельный старый загрузчик.
4. **GTNHLib 0.12.13** — обычная библиотека-мод; ставится в `mods/` вместе с остальными,
   отдельной настройки не требует. Держите его и UniMixins из одного поколения сборок
   (0.3.2 ↔ 0.12.x), как в GTNH-пакетах.
5. Клиентская часть: если у мода есть клиентская сторона (Angelica и т.п.), на клиенте
   должна быть та же пара `+unimixins-all` + мод; иначе FML честно кикнет на handshake
   (строка «Client attempting to join with N mods» показывает только число модов —
   полный список клиентских модов включается в `HaswellCore.yml`:
   `thermos.logging.clientModList: true`).

## Что смотреть в логе при первом запуске с этими модами

* `Forge Mod Loader определил N модов для загрузки` — N вырос на UniMixins (он отдаёт
  несколько mod-источников: `unimixins`, `unimixins-mixin`, `unimixins-compat`,
  `mixingasm`, `spongemixins`, `mixinbooterlegacy`, `gtnhmixins`, `mixinextras`);
* отсутствие `Duplicate mods` / `Failed to discover` — если появились, рядом лежит
  второй mixin-загрузчик (правило 2);
* отсутствие строк про `org.spongepowered.asm` в блоках загрузчика HaswellCore — ядро их
  не трогает;
* вход игрока: блок LoaderFix молчит (по умолчанию), строка входа показывает только
  число клиентских модов.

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