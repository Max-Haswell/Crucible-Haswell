# Производительность HaswellCore (Java 8, 1.7.10)

Практические профили JVM и настройки HaswellCore, которые реально влияют на тик сервера 1.7.10.
Всё проверяйте замерами (timings/TPS): флаги — это отправная точка, а не догма.

## Базовые правила

* `-Xms` равен `-Xmx` — сервер не тратит время на расширение кучи в самый неудобный момент.
* Размер кучи: 1.7.10 с модами обычно укладывается в 2–4 ГБ; больше 6–8 ГБ Java 8
  осмысленно давать только при очень большой карте и молдах (растёт цена полного GC).
* `-XX:MaxMetaspaceSize=256m` (по умолчанию в Java 8 метасpace не ограничен; моды с тонной
  классов иначе съедят память хоста молча).
* Не включайте `haswellcore.tickHandler.serverTickRate`, если на сервере есть плагины —
  настройка ломает нормальный тикрейт и многие из них.

## Профиль 1 — G1GC (универсальный, Java 8u40+)

```
java -Xms4G -Xmx4G -XX:MaxMetaspaceSize=256m \
  -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -XX:+ParallelRefProcEnabled \
  -XX:+UseStringDeduplication \
  -jar HaswellCore-1.7.10-vN.jar nogui
```

`UseStringDeduplication` на 1.7.10 даёт заметный выигрыш памятью (много дублирующихся строк
нимов/чанков). Если на вашей версии Java 8u G1 ведёт себя странно (длинные паузы на больших
кучах) — переходите на профиль 2.

## Профиль 2 — CMS (классика для 1.7.10)

```
java -Xms4G -Xmx4G -XX:MaxMetaspaceSize=256m \
  -XX:+UseConcMarkSweepGC -XX:+UseParNewGC \
  -XX:CMSInitiatingOccupancyFraction=70 -XX:+UseCMSInitiatingOccupancyOnly \
  -XX:+ParallelRefProcEnabled -XX:+UseStringDeduplication \
  -jar HaswellCore-1.7.10-vN.jar nogui
```

CMS стабильнее держит низкий тик-время на длинных сессиях с большим числом чанков, но
требует запаса кучи (не забивайте её под завязку — CMS нужно место для concurrent-сборки).

Эти наборы — адаптация идей Aikar'а под Java 8 и 1.7.10: оригинальные скрипты Aikar
заточены под более новые версии MC и другие JVM-гипотезы, здесь оставлено только то,
что осмысленно для 1.7.10.

## Affinity locking в HaswellCore.yml

Ключ `cauldron.optimization.affinityLocking` (по умолчанию `false`). При `true` сервер при
старте world-цикла вызывает `AffinityLock.acquireCore()` (библиотека `net.openhft:affinity`)
и привязывает главный поток к конкретному ядру CPU; в лог:

* `[HaswellCore] We're locked in! ...` — ядро захвачено, дамп захватов;
* `[HaswellCore] Couldn't bind to a CPU core!` — захват не удался (например, shared vCPU,
  неподдерживаемый native backend или нехватка доступных CPU); сервер продолжает запуск без affinity;
* `[HaswellCore] Refusing to lock affinity, disabled in HaswellCore.yml` — ключ выключен (норма).

Когда имеет смысл: выделенный сервер с фиксированным числом ядер и свободными ядрами под
главный поток. Когда НЕ имеет смысла: VPS/контейнеры с shared vCPU, гипервизоры, машины с
нагрузкой от других сервисов — привязка одного потока там даёт шум, а не выигрыш. Альтернатива
— привязка всего процесса через `taskset -c 0-3 java ...` (Linux) или `start /affinity <hex-mask> java ...`
(Windows CMD). На Windows доступность OpenHFT-захвата зависит от native backend, поэтому
процессная маска предпочтительнее, если нужно ограничить Java сервер конкретными ядрами.

## Тики и чанки в HaswellCore.yml

| ключ | default | смысл |
|---|---|---|
| `cauldron.settings.chunkGCGracePeriod` | 0 | период молчания чанка перед выгрузкой; больше — меньше перезагрузок, больше память |
| `haswellcore.noGrassChunkLoading` | true | трава не грузит чанки своим тиком |
| `haswellcore.tickHandler.serverTickRate` | 20 | искусственный тикрейт; ЛОМАЕТ плагины — не трогать |
| `cauldron.optimization.redstoneRepeaterUpdateSpeed` | -1 | троттлинг обновлений репитеров (мс) |
| `cauldron.optimization.redstoneTorchUpdateSpeed` | -1 | троттлинг обновлений факелов (мс) |

Глобальные игровые настройки (view-distance, entity-activation и т.п.) — в `spigot.yml`
(секции `world-settings`/`entity-activation`), они наследуются на все миры.

## Замеры

* `timings.*` в `HaswellCore.yml` — система таймингов Thermos: `timings.verbose`,
  `timings.ultraverbose` и т.д.; включайте на проблемном сервере, выключайте на проде.
* TPS-падения при нормальном GC — почти всегда моды/чанки, а не флаги JVM: сначала
  `cauldron.logging.worldLeakDebug=true` и timings, потом эксперименты с JVM.