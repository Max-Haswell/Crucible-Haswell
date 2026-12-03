# Карта конфигурационных файлов Haswell

Какие файлы живут рядом с jar, за что отвечают и что можно править руками.

## Основные файлы

| файл | владелец | назначение |
|---|---|---|
| `Haswell.yml` | `io.github.haswell.util.config` | главный конфиг: настройки Haswell и перенесённые legacy-ключи |
| `inject.properties` | бутстрап | свойства `-D` до старта JVM-ядра: `haswell.*` (язык, целостность библиотек, репозитории). Создаётся при первом запуске **с закомментированным шаблоном** всех ключей и никогда не перезаписывается |
| `server.properties` | vanilla | ванильные настройки сервера |
| `eula.txt` | vanilla | acceptance EULA |

## Легаси-файлы (читаются, но большинство ключей мертво)

| файл | владелец | статус |
|---|---|---|
| `spigot.yml` | `org.spigotmc.SpigotConfig` | живые настройки Spigot-слоя (world-секции, таймауты, сообщения) |
| `cauldron.yml` | `net.minecraftforge.cauldron.configuration.CauldronConfig` | почти весь мёртв: из живых ключей остался только `plugin-settings.allow-reload` (fallback для `/reload`) |
| `entities.yml` | `SushchestvoConfig` | **данные** маппинга id сущностей — не редактировать руками |
| `tileentities.yml` | `TileEntityConfig` | **данные** маппинга id тайл-сущностей — не редактировать руками |
| `bukkit.yml`, `commands.yml`, `help.yml` | Bukkit-слой | при первом запуске записываются дословно из jar (комментарии-описания сохраняются); русский вариант — флаг `haswell.language=ru` |
| `permissions.yml` | — | ядро Haswell его **больше не создаёт** (ванильный CraftBukkit распечатывал пустой 0-байтовый файл при каждом первом запуске — это убрано). Если положить свой `permissions.yml` рядом с jar, ядро его прочитает и зарегистрирует кастомные разрешения; ключ `permissions-file` в `bukkit.yml` задаёт имя файла |

`entities.yml`/`tileentities.yml` — это не настройки, а таблицы переименования числовых id для
старых миров: мир хранит id, актуальные на момент сохранения, и эти файлы связывают их с текущими
именами. Ручное редактирование сломает совместимость миров.

## Миграция в Haswell.yml

Ключи, которые уже переехали в `Haswell.yml` (группы `cauldron.settings.*`, `cauldron.optimization.*`,
`cauldron.logging.*`, `haswell.*`, `timings.*`), читаются из нового файла. Последний живой ключ
`cauldron.yml` — `plugin-settings.allow-reload` — продублирован в `Haswell.yml` как
`plugin-settings.allowReload`; при `/reload` сначала проверяется `Haswell.yml`, значение
`cauldron.yml` учитывается как fallback для существующих серверов.

При старте `Haswell.yml` перезаписывается: неизвестные ключи (опечатки) игнорируются, но
попадают в предупреждение `[Haswell] Unknown key(s) in Haswell.yml ...` — если такая строка
появилась в логе, настройка не применяется; проверьте написание ключа.

Описания параметров пишутся на русском или английском по `haswell.language`
(см. [localization.md](localization.md)) — русский включается **только явным флагом**.
Заголовки и построчные описания настроек `cauldron.yml`, `entities.yml`,
`tileentities.yml` и `spigot.yml` при `haswell.language=ru` пишутся тоже по-русски
(пары EN→RU лежат в `haswell-core-lang/comments.properties`). Уже существующие на
диске файлы ядро никогда не перезаписывает — язык применяется только при создании
нового файла.

## renamed-mods.properties — переименования modId без пересборки

Мир хранит id мода, актуальный на момент сохранения. Когда core-мод переименовывается
(было `Crucible` — стало `Haswell`), таблица соответствий вшита в `FMLContainer`. Чтобы
добавить новое переименование без патча FML, создайте рядом с jar файл
`renamed-mods.properties`:

```properties
# oldId=newId, по одной паре на строку
Crucible=Haswell
StarayaNova=Novaya
```

Файл объединяется с встроенной таблицей; записи из файла приоритетнее. Если файл нечитаем,
ядро продолжает использовать встроенную таблицу и пишет предупреждение в лог.

## Свойства бутстрапа (inject.properties)

| ключ | значения | смысл |
|---|---|---|
| `haswell.language` | `ru` / `en` | язык консоли и комментариев `Haswell.yml` |
| `haswell.libraryIntegrity` | `strict` (default) / `warn` | поведение при изменённых библиотеках (патчи лаунчера) |
| `haswell.console.langdir` | путь | папка внешних словарей (default `haswell-core-lang/`) |
| `haswell.skipLibraryVerification` | `true` | пропустить проверку целостности библиотек |
| `haswell.skipFixClasspath` | `true` | не чинить `java.class.path` из манифеста |
| `haswell.rfb.enabled` | `true` (default) / `false` | цепочка запуска RFB; см. [gravitlauncher.ru.md](gravitlauncher.ru.md) |

Старые ключи `crucible.*` зеркалятся в `haswell.*` автоматически — существующие
`inject.properties` продолжают работать после ребрендинга.