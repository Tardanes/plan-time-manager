# Ритм — Интервальный циклический будильник для Android

[![Android CI](https://img.shields.io/badge/Android-API%2026%E2%80%9335-3DDC84?logo=android&logoColor=white)](#требования-и-стек)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](#требования-и-стек)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

Нативное Android-приложение на Kotlin для построения графика дня и привычек с помощью **циклических интервальных будильников**.  
Спроектировано с акцентом на надёжность срабатывания в фоне и Doze (включая Android 14–17 / Pixel), честный системный канал будильника (`STREAM_ALARM`), быстрый отзывчивый интерфейс и минимум зависимостей.

---

## Возможности

### 1. Поведение при срабатывании (как у будильника Google)
- **Честный системный канал будильника:** звук идёт строго через `AudioAttributes.USAGE_ALARM` (`STREAM_ALARM`) с собственной громкостью будильника, независимо от громкости мультимедиа, звонка и уведомлений. Кнопки громкости на экране звонка управляют именно `STREAM_ALARM`.
- **Звук, вибрация и авто-таймаут:** волновая вибрация через `VibrationAttributes.USAGE_ALARM` / `AudioAttributes.USAGE_ALARM` и автоматическое отключение сигнала при бездействии (по умолчанию 5 мин, настраивается 1–15 мин).
- **Два режима отображения:**
  - **Экран выключен или заблокирован:** полноэкранный интерфейс звонка поверх экрана блокировки (`setShowWhenLocked`, `setTurnScreenOn`, `fullScreenIntent` + Foreground Service).
  - **Экран разблокирован и активен:** всплывающее heads-up уведомление с быстрыми кнопками «Отключить» / «Отложить» и переходом на экран звонка.
- **Одновременное срабатывание нескольких будильников:** единый экран звонка с явным заголовком *«Сработало будильников: N»*, списком всех активных сигналов, индивидуальными кнопками и общими крупными кнопками «Отключить все» / «Отложить все».

### 2. Честная логика циклических интервалов
- Любое количество будильников в локальной БД **Room** (создание, редактирование, включение/выключение, удаление).
- Ручной ввод интервала в часах и минутах + быстрые пресеты (`15 мин`, `30 мин`, `1 ч`, `2 ч`, `3 ч`, `4 ч`, `6 ч`, `8 ч`) и настраиваемое время «Отложить» (`5`, `10`, `15`, `30 мин` или своё).
- **Ключевое правило отсчёта:**
  - нажатие **«Отложить»** переносит текущий сигнал на `N` минут без сброса основного цикла;
  - нажатие **«Отключить»** останавливает сигнал и запускает отсчёт следующего интервала **строго от момента нажатия «Отключить»**.
- Цикл повторяется бесконечно, пока будильник не выключен вручную или массовой кнопкой «Сон».

### 3. Простая модель «День» и «Сон» без папок и тегов
- У каждого будильника (в списке и в редакторе) есть два переключателя (по умолчанию оба включены):
  - **«Включать кнопкой День»**
  - **«Выключать кнопкой Сон»**
- Позволяет делать исключения в один клик (например, отключать на сон все привычки, кроме одного важного будильника).

### 4. Два виджета на рабочем столе и две плитки Quick Settings
- **«День»** (виджет рабочего стола + плитка в шторке быстрых настроек): включает все будильники с флагом «День», не сбивая уже идущий отсчёт активных.
- **«Сон»** (виджет рабочего стола + плитка в шторке быстрых настроек): выключает все активные (в том числе звонящие) будильники с флагом «Сон».

### 5. Надёжность и встроенная диагностика
- Точное планирование через `AlarmManager.setAlarmClock(...)` (обход Doze и App Standby).
- Автоматическое восстановление расписания после перезагрузки (`BOOT_COMPLETED`), обновления приложения, смены времени/часового пояса и выдачи разрешения точных будильников.
- Экран **«Надёжность и разрешения»** с живой проверкой `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM`, `USE_FULL_SCREEN_INTENT`, `POST_NOTIFICATIONS`, оптимизации батареи, прямыми переходами в системные настройки и кнопкой **«Тестовый звонок (через 5 сек)»**.

---

## Требования и стек

| Параметр | Значение |
|---|---|
| Язык | Kotlin 2.0.21 |
| Минимальная версия Android | **API 26** (Android 8.0 Oreo) |
| Целевая / компиляционная SDK | **API 35** (совместимость с Android 14–17) |
| UI | Material 3 XML Views + ViewBinding + RecyclerView (без тяжёлого оверхеда) |
| Хранилище | Room 2.6.1 (KSP) + SharedPreferences |
| Асинхронность | Kotlin Coroutines + StateFlow |
| DI | Ручной контейнер `AppContainer` (без Hilt/Dagger) |
| Тестирование | JUnit 4, Coroutines Test, Room in-memory, Robolectric 4.14 |

---

## Быстрый старт

### Требования для сборки
- JDK 17
- Android SDK Platform 35 (`platforms;android-35`) и Build-Tools 35 (`build-tools;35.0.0`)

### Сборка и запуск тестов
```bash
# 1. Клонировать репозиторий
git clone <URL_РЕПОЗИТОРИЯ>
cd plan-time-manager

# 2. Собрать debug APK
./gradlew assembleDebug

# 3. Запустить все локальные unit- и Robolectric-тесты
./gradlew testDebugUnitTest

# 4. Установить на подключённый смартфон по ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Готовый APK после сборки находится в `app/build/outputs/apk/debug/app-debug.apk`.  
Для сборки оптимизированного release APK (с R8/ProGuard) используйте `./gradlew assembleRelease`.

---

## Структура проекта

```text
plan-time-manager/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/plantimemanager/alarm/
│       │   │   ├── data/          # Room (Entity, DAO, DB), Repository, SettingsStore
│       │   │   ├── di/            # AppContainer (ручной DI)
│       │   │   ├── diagnostics/   # Проверка разрешений и Intents в системные настройки
│       │   │   ├── domain/        # Модели, CyclicAlarmEngine, AlarmController
│       │   │   ├── receiver/      # AlarmTrigger, Notification Actions, Boot/Time recovery
│       │   │   ├── scheduler/     # SystemAlarmScheduler (AlarmManager.setAlarmClock)
│       │   │   ├── service/       # AlarmRingingService, USAGE_ALARM Audio & Vibrator, WakeLock
│       │   │   ├── tile/          # Quick Settings плитки «День» и «Сон»
│       │   │   ├── ui/            # MainActivity, EditorBottomSheet, AlarmRingActivity, Diagnostics
│       │   │   └── widget/        # Виджеты рабочего стола «День» и «Сон»
│       │   └── res/               # Layouts, vector drawables, light/dark themes, strings
│       └── test/                  # Unit-тесты движка, Room-контроллера и Robolectric-тесты
├── docs/
│   ├── ARCHITECTURE.md            # Подробная архитектура и машина состояний
│   └── ANDROID_RELIABILITY.md     # Особенности Android 14–17 и чек-лист живого теста
├── .github/workflows/             # GitHub Actions CI (сборка + тесты)
├── CHANGELOG.md
├── CONTRIBUTING.md
└── LICENSE
```

---

## Документация

- **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)** — слои приложения, машина состояний циклического будильника, схема БД и модель синхронизации.
- **[docs/ANDROID_RELIABILITY.md](docs/ANDROID_RELIABILITY.md)** — детали Doze, `foregroundServiceType`, `USAGE_ALARM`, полноэкранных уведомлений и чек-лист проверки на реальном смартфоне.
- **[CHANGELOG.md](CHANGELOG.md)** — история версий.
- **[CONTRIBUTING.md](CONTRIBUTING.md)** — правила разработки и запуска проверок.

---

## Лицензия

Проект распространяется под лицензией [MIT](LICENSE).
