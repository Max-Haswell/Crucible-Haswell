# Карта конфигурационных файлов HaswellCore

Какие файлы живут рядом с jar, за что отвечают и что можно править руками.

## Основные файлы

| файл | владелец | назначение |
|---|---|---|
| `HaswellCore.yml` | `io.github.haswellcore.util.config` | главный конфиг: настройки HaswellCore и перенесённые legacy-ключи |
| `inject.properties` | бутстрап | свойства `-D` до старта JVM-ядра: `haswellcore.*` (язык, целостность библиотек, репозитории). Создаётся при первом запуске **с закомментированным шаблоном** всех ключей и никогда не перезаписывается |
| `server.properties` | vanilla | ванильные настройки сервера |
| `eula.txt` | vanilla | acceptance EULA |

## Легаси-файлы (читаются, но большинство ключей мертво)

| файл | владелец | статус |
|---|---|---|
| `spigot.yml` | `org.spigotmc.SpigotConfig` | живые настройки Spigot-слоя (world-секции, таймауты, сообщения) |
| `cauldron.yml` | `net.minecraftforge.cauldron.configuration.CauldronConfig` | почти весь мёртв: из живых ключей остался только `plugin-settings.allow-reload` (fallback для `/reload`) |
| `entities.yml` | `SushchestvoConfig` | **данные** маппинга id сущностей — не редактировать руками |
| `tileentities.yml` | `TileEntityConfig` | **данные** маппинга id тайл-сущностей — не редактировать руками |
| `bukkit.yml`, `commands.yml`, `help.yml` | Bukkit-слой | при первом запуске записываются дословно из jar (комментарии-описания сохраняются); русский вариант — флаг `haswellcore.language=ru` |
| `permissions.yml` | — | ядро HaswellCore его **больше не создаёт** (ванильный CraftBukkit распечатывал пустой 0-байтовый файл при каждом первом запуске — это убрано). Если положить свой `permissions.yml` рядом с jar, ядро его прочитает и зарегистрирует кастомные разрешения; ключ `permissions-file` в `bukkit.yml` задаёт имя файла |

`entities.yml`/`tileentities.yml` — это не настройки, а таблицы переименования числовых id для
старых миров: мир хранит id, актуальные на момент сохранения, и эти файлы связывают их с текущими
именами. Ручное редактирование сломает совместимость миров.

## Миграция в HaswellCore.yml

Файл назывался `Haswell.yml` до переименования ядра в HaswellCore (релиз v18): при первом
запуске старый файл **копируется** в `HaswellCore.yml`, сам `Haswell.yml` не удаляется и не
читается (строка `[HaswellCore] Copied Haswell.yml to HaswellCore.yml...` переводится на
русский вместе с консолью). Имена ключей внутри конфига (`haswell_*`) сохранены без
изменений - их переименование сбросило бы настройки существующих серверов.

Ключи, которые уже переехали в `HaswellCore.yml` (группы `cauldron.settings.*`, `cauldron.optimization.*`,
`cauldron.logging.*`, `haswellcore.*`, `timings.*`), читаются из нового файла. Последний живой ключ
`cauldron.yml` — `plugin-settings.allow-reload` — продублирован в `HaswellCore.yml` как
`plugin-settings.allowReload`; при `/reload` сначала проверяется `HaswellCore.yml`, значение
`cauldron.yml` учитывается как fallback для существующих серверов.

При старте `HaswellCore.yml` перезаписывается: неизвестные ключи (опечатки) игнорируются, но
попадают в предупреждение `[HaswellCore] Unknown key(s) in HaswellCore.yml ...` — если такая строка
появилась в логе, настройка не применяется; проверьте написание ключа.

Описания параметров пишутся на русском или английском по `haswellcore.language`
(см. [localization.md](localization.md)) — русский включается **только явным флагом**.
Заголовки и построчные описания настроек `cauldron.yml`, `entities.yml`,
`tileentities.yml` и `spigot.yml` при `haswellcore.language=ru` пишутся тоже по-русски
(пары EN→RU лежат в `haswellcore-lang/comments.properties`). Уже существующие на
диске файлы ядро никогда не перезаписывает — язык применяется только при создании
нового файла.

## renamed-mods.properties — переименования modId без пересборки

Мир хранит id мода, актуальный на момент сохранения. Когда core-мод переименовывается
(было `Crucible` — стало `HaswellCore`), таблица соответствий вшита в `FMLContainer`. Чтобы
добавить новое переименование без патча FML, создайте рядом с jar файл
`renamed-mods.properties`:

```properties
# oldId=newId, по одной паре на строку
Crucible=HaswellCore
StarayaNova=Novaya
```

Файл объединяется с встроенной таблицей; записи из файла приоритетнее. Если файл нечитаем,
ядро продолжает использовать встроенную таблицу и пишет предупреждение в лог.

## Свойства бутстрапа (inject.properties)

| ключ | значения | смысл |
|---|---|---|
| `haswellcore.language` | `ru` / `en` | язык консоли и комментариев `HaswellCore.yml` |
| `haswellcore.libraryIntegrity` | `strict` (default) / `warn` | поведение при изменённых библиотеках (патчи лаунчера) |
| `haswellcore.console.langdir` | путь | папка внешних словарей (default `haswellcore-lang/`) |
| `haswellcore.skipLibraryVerification` | `true` | пропустить проверку целостности библиотек |
| `haswellcore.skipFixClasspath` | `true` | не чинить `java.class.path` из манифеста |
| `haswellcore.rfb.enabled` | `true` (default) / `false` | цепочка запуска RFB; см. [gravitlauncher.ru.md](gravitlauncher.ru.md) |

Старые ключи `haswell.*` (до переименования v18) продолжают работать: бутстрап зеркалирует
их в `haswellcore.*`, если новые не заданы явно. То же касается `-Dhaswell.language=ru`.
Внешняя папка словарей до переименования `haswell-core-lang/` тоже подхватывается, если
новая `haswellcore-lang/` не создана.

Старые ключи `crucible.*` зеркалятся в `haswellcore.*` автоматически — существующие
`inject.properties` продолжают работать после ребрендинга.