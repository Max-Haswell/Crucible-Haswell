# Haswell — предложения по улучшению и модернизации

Аудит кодовой базы: декабрь 2025 (сборка v9). Ограничения, которые соблюдаем всегда:
Java 8 у игроков, GravitLauncher v5.4.5, сценарий «скачал лаунчер — играешь».
Обновления RetroFuturaBootstrap и загрузочных библиотек — на hold до отдельного
решения (см. п. 4.1).

Метки: Effort — XS/S/M/L; Risk — вероятность сломать существующие сервера/миры.

## 1. Конфигурации: объединить и почистить

1.1 **Один файл вместо зоопарка.** Сейчас живут `Haswell.yml` (новый фреймворк
`io.github.haswell.util.config`), `cauldron.yml` (легаси `CauldronConfig` + `Setting`),
`spigot.yml`, а поверх старых настроек — `SushchestvoConfig` (сущности),
`TileEntityConfig`, `CauldronWorldConfig`. Предложение: всё переносить в `Haswell.yml`;
при первом старте читать старые ключи из легаси-файлов и записывать в новый с предупреждением;
через 2–3 релиза легаси-чтение удалить.
Effort: M · Risk: низкий (есть миграция и fallback).

1.2 **Вычистить мёртвые ссылки в шапках конфигов.** У `SushchestvoConfig` шапка рекламирует
IRC `#cauldron @ esper.net` и форум `cauldron.minecraftforge.net` (оба мертвы); у спигот-
легаси — ссылки spigotmc. Заменить на актуальные адреса проекта.
Effort: S · Risk: нет.

1.3 **Валидация при старте.** Писать предупреждение о неизвестных ключах в `Haswell.yml`
(опечатки админа сейчас молча игнорируются) и о значениях вне допустимого диапазона.
Effort: S · Risk: нет.

## 2. Мёртвые и тяжёлые зависимости (самый большой выигрыш)

2.1 **Scala-стек — ноль использований в исходниках**: `scala-compiler`, `scala-library`,
`scala-reflect`, `scala-swing`, `scala-actors`, `scala-continuations`, `scala-parser-combinators`
(2.11.x), `akka-actor_2.11`, `com.typesafe:config`. `scala-swing` на headless-сервере вообще
лишний. Это десятки мегабайт в `libraries/` и при первом скачивании. Удалить из `libraries`
(проверить смоук-тестом; при необходимости перевести в `Haswell-Deferred-Libs`).
Effort: S · Risk: низкий.

2.2 **`jetty-servlet 9.0.3.v20130506` (2013 год) + `javax.servlet-api`** — ноль использований.
Удалить.
Effort: S · Risk: нет.

2.3 **`slf4j-simple 1.6.2`** — ни одного импорта slf4j в ядре. Удалить (или заменить на nop,
если какая-то из библиотек всё же логирует через slf4j).
Effort: S · Risk: нет.

2.4 **`nashorn-core 15.4`** подключается только на Java 11+ (`deferredLibraries`), но
скачивается всегда. На Java 8-серверах это лишний трафик и место. Предложение: не скачивать
на Java 8.
Effort: S · Risk: низкий.

2.5 Проверить использование `commons-cli 1.3`, `jcommander 1.30`, `opencsv 2.0`; если живые —
обновить до версий, совместимых с Java 8.
Effort: S · Risk: нет.

## 3. Мёртвые сетевые сервисы и легаси-файлы

3.1 **`AutoUpdater` + `BukkitDLUpdaterService`**: `updater.check()` при каждом старте ходит на
`dl.bukkit.org` — сервис мёртв с ~2014 года. Удалить вместе с сообщениями «update at
dl.bukkit.org» в `CraftServer`.
Effort: S · Risk: нет.

3.2 **`Metrics` (`org.spigotmc.Metrics`, id 6555)** в `HaswellModContainer` шлёт статистику на
мёртвый бэкенд. Удалить или заменить на bStats, если статистика нужна.
Effort: S · Risk: нет.

3.3 **Вендорный `jline`** (`AnsiWindowsTerminal` + `internal`): ссылок в коде нет, цветную
консоль закрывает JANSI + log4j2. Удалить.
Effort: S · Risk: нет.

3.4 **`build.gradle.bak`** в корне — легаси-файл. Удалить.
Effort: XS · Risk: нет.

## 4. На hold / осторожно

4.1 **RFB 1.1.0 → 1.1.2** и прочие обновления загрузочных библиотек — на hold по решению
владельца (авторизация под GravitLauncher v5.4.5). Не трогаем без отдельного согласования.

4.2 **`io.github.cruciblemc:launchwrapper:1.13` — не менять**: это RFB-патченый launchwrapper;
ванильный ломает запуск (проверено смоук-тестом на v6→v7).

4.3 **gson 2.14 в ядре vs 2.10.1 из ServerWrapper (GravitLauncher)**: диагностика запуска уже
показывает, какой gson побеждает; следующий шаг — задокументировать порядок classpath или
вынести gson в изолированный загрузчик.
Effort: M.

## 5. Сборка и CI

5.1 **Строгая проверка патчей перед сборкой**: шаг `git apply --check -p2` по всем `patches/**`
— ловит дрейф контекста до дорогого decompile (сейчас `ContextualPatch` молча допускает fuzz=2).
Effort: S · Risk: нет.

5.2 Проверить, что кэш Gradle ловит результат decompile (`ZIP_DECOMP_CDN`), иначе каждая
сборка пересобирает декемпиляцию заново.
Effort: S · Risk: нет.

5.3 Прикладывать `boot-2.log` смоук-тест как asset релиза — удобно для баг-репортов.
Effort: XS · Risk: нет.

## 6. Эксплуатация и документация

6.1 **Русские доки**: перевести `docs/gravitlauncher.md` (или добавить RU-версию); описания
релизов уже на русском.
Effort: S.

6.2 **`docs/performance.md`**: профили JVM для Java 8 (флаги в духе Aikar'а, адаптированные под
1.7.10), что даёт affinity locking из `Haswell.yml`.
Effort: S.

6.3 **Скрипт бэкапа мира с ротацией** (`world`, `DIM-1`, `level.dat`) — bash + bat в репозитории.
Effort: S.

6.4 **`mods-test/`** — «ясля» тестовых модов для CI: собрать сервер с 2–3 модами и прогнать
смоук-тест.
Effort: M.

## 7. Мелочи кода

7.1 Вынести таблицу переименований modId в `FMLContainer` (Crucible → Haswell) из хардкода в
конфиг/константы — будущие переименования не будут требовать патча FML.
Effort: XS.

7.2 `HaswellCommand`: строка «(Thermos fork by CrucibleMC Team)» — атрибуция корректна, но её
можно вынести в конфиг или убрать, если не нужна.
Effort: XS.

7.3 Проверить, что `WatchdogThread` не спамит на выделенных 1.7.10-серверах.
Effort: XS.