# Haswell за GravitLauncher (ServerWrapper)

Русская версия [gravitlauncher.md](gravitlauncher.md).

GravitLauncher [LaunchServer](https://github.com/GravitLauncher/Launcher) умеет запускать сервер
Haswell как обычный сервер Minecraft, а `ServerWrapper.jar` привязывает сервер к авторизации
GravitLauncher, чтобы могли заходить непремийные игроки, вошедшие через лаунчер.

Здесь описано, как это настроить с Haswell, и что ядро делает для совместимости с ServerWrapper
(проверено на GravitLauncher **v5.4.5**).

## Требования

* GravitLauncher v5.4.5 или новее (LaunchServer + `ServerWrapper.jar` из релизных артефактов).
  Внимание: лаунчер 5.6.0+ требует Java 17+ для itself; ServerWrapper работает на Java 8+.
  Версия 5.7.13 для игроков не подходит — она потянет за собой Java 17 у клиентов.
* Релизный jar Haswell (`Haswell-1.7.10-<версия>.jar`) с папкой `libraries/`.
* `online-mode=true` в `server.properties` — AuthLib от GravitLauncher проверяет сессии игроков
  по auth-серверу лаунчера, поэтому проверка сессий должна оставаться включённой.

## Установка

1. В консоли LaunchServer создайте токен для сервера:

   ```
   token server <имя-сервера> std true
   ```

2. В каталоге сервера (рядом с jar Haswell) скопируйте `ServerWrapper.jar` и запустите:

   ```
   java -jar ServerWrapper.jar setup
   ```

   Ответьте на вопросы:
   * *имя файла jar сервера* — `Haswell-1.7.10-<версия>.jar`. ServerWrapper читает `Main-Class`
     из манифеста jar (`cpw.mods.fml.relauncher.ServerLaunchWrapper`) и проверяет, что класс
     загружается, — это так: манифест Haswell выбирается правильно, даже если `ServerWrapper.jar`
     стоит перед ним в classpath.
   * *имя сервера* — имя профиля сервера в LaunchServer.
   * *адрес websocket* — `ws://<хост-launchserver>:<порт>/api`.
   * *токен сервера* — токен из шага 1.

   Будут записаны `ServerWrapperConfig.json` и `start.sh`/`start.bat`, которые запускают:

   ```
   java -cp ServerWrapper.jar:Haswell-1.7.10-<версия>.jar pro.gravit.launcher.server.ServerWrapper
   ```

3. Запустите сервер. При самом первом запуске Haswell скачает свои `libraries/` и завершится с
   сообщением `Haswell installed! A restart is required to be able to boot.` — запустите ещё раз
   (LaunchServer сам перезапускает управляемые процессы).

## Авторизация игроков (AuthLib)

Чтобы заходили непремийные игроки (аккаунты GravitLauncher), сервер должен использовать замену
`com.mojang.authlib` от лаунчера. Есть два поддерживаемых способа.

### Вариант A — AuthLib первым в classpath (рекомендуется)

Скопируйте authlib-jar лаунчера рядом с `ServerWrapper.jar` и поставьте его **первым** в classpath
стартового скрипта:

```
java -cp authlib-<версия>.jar:ServerWrapper.jar:Haswell-1.7.10-<версия>.jar pro.gravit.launcher.server.ServerWrapper
```

Ничего на диске не меняется, поэтому строгая проверка библиотек Haswell по умолчанию продолжает
работать.

### Вариант B — `ServerWrapper installAuthlib`

```
java -jar ServerWrapper.jar installAuthlib authlib.jar
```

Это перезаписывает authlib из лаунчера во всех jar серверного каталога, которые содержат
`com/mojang/authlib`. В установке Haswell это `libraries/net/minecraft/server/1.7.10/server-1.7.10.jar`
(ванильный серверный jar несёт authlib внутри себя).

Haswell сверяет библиотеки с записанными MD5-контрольными суммами и при следующем запуске
скачает файл заново, молча отменяя патч лаунчера. Чтобы сохранить пропатченный файл,кажите Haswell
хранить изменённые библиотеки вместо замены — либо в стартовом скрипте:

```
java -Dhaswell.libraryIntegrity=warn -cp ServerWrapper.jar:Haswell-1.7.10-<версия>.jar pro.gravit.launcher.server.ServerWrapper
```

либо в `inject.properties` (создаётся рядом с jar при первом запуске):

```
haswell.libraryIntegrity=warn
```

Как альтернатива свойству, впишите `skip` в файл контрольной суммы пропатченного jar
(`libraries/net/minecraft/server/1.7.10/server-1.7.10.jar.md5`) — Haswell пропускает проверку любой
библиотеки, у которой в файле суммы стоит `skip`.

С `haswell.libraryIntegrity=warn` Haswell по-прежнему скачивает *отсутствующие* библиотеки, но
*изменённые* оставляет с предупреждением, так что патчи лаунчера переживают перезапуски.
По умолчанию (`strict`) старое поведение: любое расхождение контрольной суммы считается
повреждением, и файл скачивается заново.

## Что ядро делает ради совместимости с ServerWrapper

* **Выбор манифеста** — Haswell читает свою версию/метаданные из того `META-INF/MANIFEST.MF`
  в classpath, который несёт `Forge-Version`, а не из первого jar (первым идёт ServerWrapper.jar).
* **Починка свойства classpath** — записи манифеста `Class-Path` разрешаются относительно папки
  самого серверного jar и дописываются в `java.class.path`, поэтому бутстрап и FML находят все
  библиотеки независимо от рабочего каталога и обёртки.
* **Сторонние загрузчики классов** — когда обёртка грузит jar Haswell своим `URLClassLoader`
  (режим `LAUNCHER`-загрузчика ServerWrapper), манифестный `Class-Path` этим загрузчиком не
  разрешается. Бутстрап-классы (RetroFuturaBootstrap, ASM) тогда резвятся через резервный
  загрузчик, собранный из расположения серверного jar и исправленного `java.class.path`.
* **Политика целостности библиотек** — `haswell.libraryIntegrity` (`strict`/`warn`), описана выше,
  чтобы внешне пропатченные библиотеки не откатывались при каждом перезапуске.

## Диагностика запуска и переключатель RFB

Каждый запуск печатает одну строку диагностики с jar-ами, которые реально подают
чувствительные к безопасности бутстрап-классы:

```
[Haswell] Boot diagnostics: Java 1.8.0_482 (amd64), authlib from server-1.7.10.jar, gson from Haswell-1.7.10-<версия>.jar, RFB from RetroFuturaBootstrap-1.1.0.jar
```

Начните читать её при проблемах с авторизацией или загрузкой классов под обёрткой: она показывает,
какой jar в classpath побеждает для AuthLib, gson и RetroFuturaBootstrap (побеждает первый
поставщик в `java.class.path`) — ровно та информация, которая нужна, чтобы заметить jar обёртки,
перекрывающий библиотеки ядра.

Точка входа FML-бутстрапа по умолчанию — RetroFuturaBootstrap
(`com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread`). Учтите: launchwrapper,
поставляемый как `io.github.cruciblemc:launchwrapper:1.13`, — это RFB-патченая сборка, чей
`Launch.main` отказывается работать без RFB, поэтому чисто легаси-запуск возможен только
с ванильным launchwrapper. Флаг отказа:

```
haswell.rfb.enabled=false
```

(в `inject.properties` или как `-D`-флаг). С набором библиотек по умолчанию он честно падает
с понятной ошибкой; на Java 9+ RFB нужен в любом случае — ядро громко предупреждает в логе,
если использован легаси-путь. Если RFB отсутствует, а флаг включён, ядро откатывается на
легаси-точку входа. Переключатель ничего не меняет в том, как обёртка авторизует игроков;
он только добавляет или убирает RFB из цепочки запуска.

## Цветной вывод консоли

Когда сервер работает в настоящем оконном терминале, **только уровень** в строках лога
(`[Server thread/INFO]`) подсвечивается цветом: INFO — зелёный, WARN — жёлтый,
ERROR/FATAL — красный; остальная часть строки остаётся обычным цветом консоли.
Это log4j2-конверсия `%level` внутри `%highlight` в `log4j2.xml`, запечатанном в jar, плюс
JANSI на Windows, который переводит консоль в режим виртуального терминала, чтобы escape-коды
отрисовывались, а не превращались в мусор. Когда stdout перенаправлен куда-то ещё — например
во встроенную консоль лаунчера — log4j2 сам снимает escape-коды, и такие консоли видят обычный
текст. `-Dlog4j.skipJansi=true` отключает JANSI-обёртку Windows, если она вдруг помешает.

## Язык консоли

Сообщения консоли переводятся на русский: язык выбирается property `haswell.language`
(`ru`/`en`, в `inject.properties` или `-D`). Без явного флага консоль и комментарии
конфигов остаются английскими — системная локаль JVM не учитывается.
Словари лежат в jar в `assets/haswell-core/lang/` и перезаписываются файлами из папки
`haswell-core-lang/` рядом с jar; формат и правила — в [localization.md](localization.md).

## Устранение неполадок

* `We appear to be missing one or more essential library files.` — папка `libraries/` неполная или
  кто-то отключил установку библиотек. Уберите переопределения `-Dhaswell.skipLibraryVerification` /
  `-Dhaswell.skipFixClasspath` и запустите снова.
* Игроков выкидывает с `Failed to verify username!` при `online-mode=true` — замена AuthLib не
  действует: проверьте порядок classpath (вариант A) либо что `haswell.libraryIntegrity=warn`
  выставлен и патч пережил перезапуск (вариант B). Начните со строки `Boot diagnostics` в логе
  сервера (выше): если `authlib from ...` указывает на jar обёртки вместо серверного/AuthLib-jar,
  поменяйте порядок classpath так, чтобы нужная AuthLib побеждала.
* Ошибка сессии/авторизации появляется только при RetroFuturaBootstrap в цепочке запуска —
  поставленный launchwrapper не может стартовать без RFB, поэтому изоляционный тест: подмените
  jar на ванильный `launchwrapper` и запустите с `haswell.rfb.enabled=false`; если ошибка
  исчезла, виновник (или переменная, которую надо отлаживать) — RFB или вытекающий из него
  classpath.
* Сервер завершается сразу после `Haswell installed! A restart is required...` — это нормально
  при первом запуске после скачивания библиотек; запустите ещё раз.
* Мод сообщает `NoSuchMethodError`/`NoClassDefFoundError` в `com.google.gson` — `ServerWrapper.jar`
  это shaded-jar со своим (нереелоцированным) gson 2.10.1, и он стоит перед jar Haswell в
  classpath, поэтому игровой код может взять gson из обёртки, а не из библиотек Haswell.
  Постановка серверного jar первой чинит порядок, не ломая обёртку:
  `-cp Haswell-1.7.10-<версия>.jar:ServerWrapper.jar` (с вариантом A держите `authlib-<версия>.jar`
  перед обоими).