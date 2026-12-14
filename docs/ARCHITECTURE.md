# Архитектура проекта «Ритм»

Приложение построено по принципу чистого разделения ответственности с минимальным количеством сторонних зависимостей, чтобы обеспечить предсказуемость в фоне, высокую скорость запуска на экране блокировки и 100% тестируемость бизнес-логики без эмулятора.

---

## Слои приложения

```mermaid
flowchart TD
    UI["UI Layer\nMainActivity · AlarmEditorBottomSheet\nAlarmRingActivity · DiagnosticsActivity"]
    EXT["External Surfaces\nDay/Sleep Widgets · Quick Settings Tiles\nBroadcastReceivers (Trigger / Action / Boot)"]
    CTRL["AlarmController\n(Mutex-serialized coordinator)"]
    ENG["CyclicAlarmEngine\n(Pure deterministic state machine)"]
    REPO["AlarmRepository + Room DB\n(cyclic_alarms table)"]
    SCHED["SystemAlarmScheduler\n(AlarmManager.setAlarmClock)"]
    RING["AlarmRingingService\n(Foreground Service + USAGE_ALARM Audio/Vibration)"]
    STATE["AlarmRingingStateHolder\n(Process-wide StateFlow)"]

    UI --> CTRL
    EXT --> CTRL
    CTRL --> ENG
    CTRL --> REPO
    CTRL --> SCHED
    CTRL --> RING
    RING --> STATE
    STATE --> UI
```

### Основные компоненты

1. **`domain/engine/CyclicAlarmEngine`**
   - Чистые функции без зависимостей от Android SDK.
   - Отвечает за все переходы состояния будильника: `enable`, `disable`, `applyEdits`, `startRinging`, `snooze`, `dismiss`, `autoTimeout`, `findDueAlarms`, `findEarliestNextTrigger`, `applyDayMode`, `applySleepMode`, `recoverAfterSystemEvent`.
   - Позволяет полностью покрыть крайние случаи быстрыми JVM-тестами за миллисекунды.

2. **`domain/controller/AlarmController`**
   - Единая точка мутаций для UI, BroadcastReceiver, виджетов и плиток Quick Settings.
   - Сериализует все операции через корутинный `Mutex`, исключая гонки (например, когда пользователь нажимает «Отключить» ровно в момент срабатывания второго будильника или нажатия плитки «Сон»).
   - После любого изменения автоматически:
     1. пересчитывает ближайший слот в `AlarmScheduler`;
     2. обновляет `AlarmRingingStateHolder` / `AlarmRingingService`;
     3. уведомляет виджеты рабочего стола и плитки Quick Settings через `WidgetAndTileUpdater`.

3. **`scheduler/SystemAlarmScheduler` (паттерн одного ближайшего слота)**
   - В `AlarmManager` всегда зарегистрирован **ровно один** следующий `PendingIntent` на самый ранний `nextTriggerAtMillis` среди всех включённых незвонящих будильников (через `AlarmManager.setAlarmClock`).
   - При срабатывании `AlarmTriggerReceiver` выбирает **все** активные будильники, чей `nextTriggerAtMillis <= now + 1500 мс` (`COALESCING_WINDOW_MS`), и переводит их в звонящее состояние одной транзакцией.
   - Преимущества такого подхода:
     - нет риска упереться в лимит `AlarmManager` и нет «забытых» `PendingIntent` после массового «Сна» или удаления будильников;
     - системный индикатор ближайшего будильника в статус-баре и на экране блокировки всегда показывает истинное ближайшее время;
     - совпадающие по времени будильники гарантированно открываются на одном общем экране.

---

## Машина состояний циклического будильника

```mermaid
stateDiagram-v2
    [*] --> Disabled: Создан выключенным
    [*] --> Scheduled: Создан включённым\n(next = now + interval)

    Disabled --> Scheduled: Тумблер ON / кнопка «День»\n(next = now + interval)
    Scheduled --> Disabled: Тумблер OFF / кнопка «Сон»\n(next = null)

    Scheduled --> Ringing: Сработал AlarmManager\n(isRinging = true, next = null)

    Ringing --> Snoozed: Нажата «Отложить»\n(next = now + snoozeMinutes,\nосновной цикл не сбрасывается)
    Snoozed --> Ringing: Истёк snoozeMinutes

    Ringing --> Scheduled: Нажата «Отключить»\n(next = NOW + intervalMinutes)
    Ringing --> Scheduled: Авто-таймаут (напр. 5 мин)\n(уведомление «Пропущен»,\nnext = NOW + intervalMinutes)
    Ringing --> Disabled: Кнопка «Сон» (если includeInSleep=true)\nили выключение вручную
```

### Инвариант отсчёта
Если будильник с интервалом **60 мин** и отложением **5 мин** был включён в `10:00`:
- `11:00` — сработал сигнал;
- `11:01` — пользователь нажал **«Отложить»** → повтор запланирован на `11:06`;
- `11:06` — повторный звонок;
- `11:08` — пользователь нажал **«Отключить»** → следующий плановый сигнал будет ровно в **`12:08`** (`11:08 + 60 мин`).

---

## Схема локальной БД (Room)

Таблица `cyclic_alarms` (`CyclicAlarmEntity`):

| Колонка | Тип | Назначение |
|---|---|---|
| `id` | `Long` (PK) | Уникальный идентификатор |
| `title` | `String` | Название привычки / будильника |
| `intervalMinutes` | `Int` | Длительность цикла в минутах (`1..1440`) |
| `snoozeMinutes` | `Int` | Длительность отложения в минутах (`1..120`) |
| `isEnabled` | `Boolean` | Активен ли циклический будильник |
| `includeInDay` | `Boolean` | Включать массовым действием «День» (по умолчанию `true`) |
| `includeInSleep` | `Boolean` | Выключать массовым действием «Сон» (по умолчанию `true`) |
| `vibrate` | `Boolean` | Вибрация при срабатывании |
| `soundEnabled` | `Boolean` | Звук при срабатывании |
| `ringtoneUri` | `String?` | URI выбранной мелодии (`null` = системная `TYPE_ALARM`) |
| `nextTriggerAtMillis` | `Long?` | UTC-время следующего срабатывания (`null`, если выключен или звонит) |
| `isSnoozed` | `Boolean` | Ожидается ли сейчас повтор после «Отложить» |
| `snoozeCount` | `Int` | Счётчик отложений в текущем эпизоде |
| `isRinging` | `Boolean` | Флаг активного звонка (переживает пересоздание UI) |
| `lastDismissedAtMillis` | `Long?` | Время последнего нажатия «Отключить» |
| `createdAtMillis` | `Long` | Время создания записи |

---

## Синхронизация внешних поверхностей

Любое изменение состояния будильников (в UI, при срабатывании, из шторки или виджета) вызывает `WidgetAndTileUpdater.notifyAll(context)`:
- обновляет счётчики и `RemoteViews` обоих виджетов (`DayModeWidgetProvider`, `SleepModeWidgetProvider`);
- вызывает `TileService.requestListeningState(...)` для обеих плиток Quick Settings (`DayModeTileService`, `SleepModeTileService`), чтобы состояние и подзаголовок в шторке всегда были актуальны.
