![release](https://img.shields.io/github/v/release/Max-Haswell/Crucible-Haswell?label=release&style=flat-square)
![build](https://img.shields.io/github/actions/workflow/status/Max-Haswell/Crucible-Haswell/branch-build.yml?label=build&style=flat-square)
![HaswellCore](logo.png)

### Что такое HaswellCore?

**HaswellCore** — форк [Crucible](https://github.com/CrucibleMC/Crucible): серверная реализация
CraftBukkit и Forge для Minecraft 1.7.10, умеющая загружать моды Forge и плагины Bukkit
одновременно. Сам Crucible вырос из [Thermos](https://github.com/CyberdyneCC/Thermos), и мы
продолжаем эту линию: закрываем пробелы, оставшиеся после Crucible и Thermos, и расширяем
поддержку для тех, кто всё ещё использует 1.7.10 — поддержка давно сломанных модов и плагинов,
исправление серьёзных ошибок по мере их появления.

Точка форка — [Crucible `staging-cd1de3d` (Staging Build cd1de3d | dev-283)](https://github.com/CrucibleMC/Crucible/releases/tag/staging-cd1de3d),
коммит `cd1de3d`. Все изменения HaswellCore поверх этой базы видны в
[сравнении `cd1de3d`…`arena/26aeb1cc-crucible-haswell`](https://github.com/Max-Haswell/Crucible-Haswell/compare/cd1de3dcd8131c5d813ee86f1a502ed9270daca0...arena/26aeb1cc-crucible-haswell).

## Скачать последнюю сборку

Откройте [последний релиз HaswellCore (Latest)](https://github.com/Max-Haswell/HaswellCore/releases/latest).
В разделе **Assets** скачайте серверный `HaswellCore-1.7.10-vN.jar`; для запуска без доступа
к Maven рядом с ним распакуйте `HaswellCore-libraries.zip` из того же релиза.

Преимущества над Crucible:
+ Готовая работа с **GravitLauncher**: ядро само подключается к websocket-сервису лаунчера и
  проходит проверку сессии (LoaderFix вшит в ядро, отдельный мод не нужен), а проверки
  целостности библиотек сами понимают, что сервер запущен под ServerWrapper. Ядро настроено по
  умолчанию под **v5.4.5**, но ничто не мешает использовать и другую версию
  ([документация, RU](docs/gravitlauncher.ru.md))
+ Самовосстанавливающиеся записи MD5 библиотек: патчи лаунчера переживают перезапуски, лог чистый
+ Баннер версии ядра первой строкой лога — по присланному логу всегда видно, какая сборка дала ошибку
+ Тихий вход игрока: трассировка моста и полный список клиентских модов выключены по умолчанию
+ Каждый релиз содержит офлайн-**архив библиотек** (`HaswellCore-libraries.zip`): распакуйте его
  рядом с серверным jar — и ядро запустится, не обращаясь ни к одному maven-репозиторию
  ([руководство, RU](docs/offline-libraries.ru.md))
+ Русский вывод консоли и комментарии конфигов, включаются флагом `-Dhaswellcore.language=ru`
  ([документация, RU](docs/localization.md))
+ HC-01…HC-10: fake-players по мирам, синтетические события с отдельной секцией Timings,
  API protection-зондов WorldGuard, диагностика событий, API мод-плагинов
+ Каждая правка — отдельный коммит, CI и релиз; ревью внешних агентов разбирается публично

Возможности (наследие Crucible/Thermos):
+ Работающие и стабильные сборки под все системы
+ Улучшения производительности
+ Обновлённые библиотеки для поддержки новых плагинов
* Реализован TimingsV2
* Поддержка Java 8–21 (с встроенной версией [lwjgl3ify](https://github.com/GTNewHorizons/lwjgl3ify))
+ Встроенная иконка по умолчанию `server-icon.png`; файл, положенный рядом с jar, всегда
  приоритетнее её
+ Бэкпортированные API Bukkit (часть API требует сопутствующий мод
  [NecroTempus](https://github.com/CrucibleMC/NecroTempus))
+ Все изменения — в журнале [релизов](https://github.com/Max-Haswell/Crucible-Haswell/releases)

## Проверенная совместимость

Что проверено на совместимость и стабильность с ядром HaswellCore. Список дополняется по
мере проверки работы модов и плагинов на ядре (полная таблица и описание статусов -
в [docs/compatibility.md](docs/compatibility.md)).

| Мод / плагин | Версия | Совместимость | Стабильность |
|---|---|---|---|
| [UniMixins](https://github.com/LegacyModdingMC/UniMixins) (`+unimixins-all`) | 0.3.2 | ✅ | ✅ |
| [GTNHLib](https://github.com/GTNewHorizons/GTNHLib) | 0.12.14 | ✅ | ✅ |
| [Hodgepodge](https://github.com/GTNewHorizons/Hodgepodge) | 2.8.19 | ✅ | ✅ |
| [NotEnoughItems (NEI)](https://github.com/GTNewHorizons/NotEnoughItems) | 2.9.27-GTNH | ✅ | ✅ |
| [CodeChickenCore](https://github.com/GTNewHorizons/CodeChickenCore) | 1.5.2-GTNH | ✅ | ✅ |
| [Immersive Engineering](https://github.com/Max-Haswell/Immersive-Engineering) | 0.7.49 | ✅ | ✅ |
| [Industrial.Craft.2](https://github.com/IndustrialCraftMC/IndustrialCraft2) | 2.2.830 | — | — |

✅ — проверено на выделенном сервере с ядром HaswellCore (подтверждено логом
запуска): мод загружается и работает на серверной стороне. Имена модов ведут на
репозитории авторов; версии в таблице — обычный текст, без ссылок на теги. `—` означает,
что подтверждения в предоставленном логе нет и совместимость/стабильность не заявляются.
Работа модов на клиенте в этой таблице не оценивается: ядро — серверное, проверяется
сервер.

Immersive Engineering v0.7.49 проверен владельцем на своём сервере: ядро дошло
до Done, игрок подключился, мир сохранился. Мир ранее был сохранён на v0.7.47,
поэтому в логе есть сообщения о миграции версии и сбросе отдельных настроек.
GTNH-стек (UniMixins + GTNHLib + Hodgepodge + NEI + CodeChickenCore) проверен
вместе на HaswellCore v99: FML успешно загрузил 19 модов, игрок подключился, мир
сохранился при остановке сервера. Прежний краш v60 с Hodgepodge исправлен
патчем RegionFile и больше не воспроизводится.
Статусы ставятся только после фактической проверки. Правила установки GTNH-стека,
разбор сообщений консоли и чеклист лога — в
[документации про mixin-моды](docs/mixins-gtnh.ru.md).

## Требования к сборке
* JDK Java 8
* `JAVA_HOME`, определённый в системе

## Настройка рабочего окружения
* Получение проекта
  * Можно через IDE, либо из консоли:
    `git clone https://github.com/Max-Haswell/Crucible-Haswell.git`
* Создание workspace: `./gradlew setupHaswellCore`
* После правок базовых исходников — пересоздание патчей: `./gradlew genPatches`
* Сборка дистрибутивов: `./gradlew buildPackages`
  * Готовые пакеты появятся в `build/distributions`
* Обновление исходников
  * `git pull origin <ветка>`
  * Пересоздание workspace: `./gradlew clean setupHaswellCore`

## Документация

Точка входа для владельцу сервера — [docs/ru-wiki.md](docs/ru-wiki.md): установка, первый
запуск, конфиги, локализация, производительность, GravitLauncher, диагностики, бэкапы и
troubleshooting-чеклист. Подробные доки:

+ [GravitLauncher / ServerWrapper, офлайн-режим](docs/gravitlauncher.ru.md)
+ [Справочник HaswellCore.yml (ключи, типы, значения по умолчанию, EN/RU)](docs/config-reference.md)
+ [Обзор конфиг-файлов](docs/config-files.md)
+ [Локализация консоли и подавление шума](docs/localization.md)
+ [Производительность](docs/performance.md)
+ [GTNH-стек: UniMixins / GTNHLib / Hodgepodge](docs/mixins-gtnh.ru.md)
+ [Проверенная совместимость модов и плагинов](docs/compatibility.md)
+ [Офлайн-библиотеки](docs/offline-libraries.ru.md)
+ [ASM / StackMapTables / Mixin на Java 9+](docs/asm-frame-safety.ru.md)
+ [Roadmap и статусы](docs/roadmap.md) · [Улучшения поверх базы](docs/improvements.md)
+ [Портированные фиксы UltramineCore](docs/ultraminecore.ru.md) · [Upstream-PR Crucible](docs/upstream-crucible-prs.ru.md)

## Полезные ссылки
+ [Документация HaswellCore](docs/gravitlauncher.ru.md) — запуск под GravitLauncher, офлайн-библиотеки,
  локализация консоли и политики ядра
+ [Моды на mixin (GTNH-стек)](docs/mixins-gtnh.ru.md) — правила установки UniMixins, GTNHLib,
  Hodgepodge и что смотреть в логе
+ [Проверенная совместимость](docs/compatibility.md) — список модов и плагинов, протестированных
  на ядре (совместимость и стабильность)
+ [Сравнение с базой Crucible](https://github.com/Max-Haswell/Crucible-Haswell/compare/cd1de3dcd8131c5d813ee86f1a502ed9270daca0...arena/26aeb1cc-crucible-haswell) —
  все изменения HaswellCore поверх точки форка `cd1de3d` (Crucible `staging-cd1de3d`)
+ [Список изменений](https://github.com/Max-Haswell/Crucible-Haswell/releases) — changelog каждой сборки
+ [Сообщить об ошибке](https://github.com/Max-Haswell/Crucible-Haswell/issues) — баги и запросы фич

## Авторы и участники
* **Max-Haswell** — автор и владелец проекта.
* **arena-agent** — агент Arena.ai, реализующий изменения HaswellCore под наблюдением автора.

## Благодарности
* [Crucible](https://github.com/CrucibleMC/Crucible) — проект, форк которого мы развиваем:
  спасибо авторам Crucible за базу, с которой буквально всё началось (Crucible, в свою очередь,
  — форк Thermos)
* [Thermos](https://github.com/CyberdyneCC/Thermos) — исходный проект
* [Spigot](https://hub.spigotmc.org/stash/projects/SPIGOT/repos/spigot/browse) — несколько улучшений над Bukkit
* [Paper](https://github.com/PaperMC/Paper) — несколько улучшений над Spigot
* [lwjgl3ify](https://github.com/GTNewHorizons/lwjgl3ify) — поддержка Java 9+

### JetBrains
[<img src="https://resources.jetbrains.com/storage/products/company/brand/logos/jb_beam.png" alt="Логотип JetBrains" width="100">](https://www.jetbrains.com)

За поддержку разработки HaswellCore предоставленным
[Open Source License](https://jb.gg/OpenSourceSupport).