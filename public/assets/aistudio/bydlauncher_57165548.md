# Техническая сводка и статус проекта BYDLauncher

## 1. Обзор архитектуры и подсистемы телеметрии BYD

Проект представляет собой специализированный лаунчер для головных устройств (ГУ) автомобилей BYD на базе Android. Главная цель — максимальный сбор, обработка, отображение и сохранение телеметрических данных автомобиля без модификации системных прошивок.

### Ключевые компоненты архитектуры:
1. **`bydauto-stubs` (Модуль заглушек)**:
   * Используется только для компиляции (`compileOnly`). В итоговый APK не включается.
   * Содержит пакеты абстрактных слушателей `android.hardware.bydauto.*` (`AbsBYDAutoEnergyListener`, `AbsBYDAutoTyreListener`, `AbsBYDAutoAcListener` и др.) и интерфейсы `IBYDAutoEvent`, `IBYDAutoListener`.
   * **Важная особенность реализации**: В классах заглушек методы `onDataChanged(...)` объявлены как `final`, поэтому на стороне приложения создаются пустые анонимные экземпляры через `object : AbsBYDAuto...Listener() {}`.
2. **`BydAutoHelper.kt` (Синглутон инициализации)**:
   * Центральный менеджер экземпляров байндер-Слушателей для всех 17 подсистем автомобиля (BMS, Двигатель, Климат, TPMS, Двери, Свет и др.).
   * Безопасно инициализирует слушатели для последующего связывания с системными IPC-сервисами (`BydBinderHelper`).
3. **`PushHub` и `PushJournal` (Шина событий и локальное логирование)**:
   * Реактивная трансляция событий шины по идентификаторам параметров (**FID / Feature IDs**).
   * Автоматическая асинхронная запись входящих событий `PushEvent` в CSV-файлы журналов вида `/push_journal_YYYY-MM.csv` для сохранения истории и офлайн-анализа.

---

## 2. Итоги текущей сессии: Выполненные задачи и исправления

### А. Интеграция телеметрии в `TechActivity.kt`
* Добавлен реактивный мост `PushHub.events` $\rightarrow$ `TechActivity`.
* Реализован 2-этапный алгоритм вывода:
  1. При старте активити вычитывает последние значения всех параметров из текущего CSV-журнала `PushJournal` (мгновенный вывод истории).
  2. Затем подписывается на живой поток `PushHub` для динамического обновления элементов UI.
* **Поддерживаемые и выведенные метрики**:
  * **TPMS**: Давление (автоматическая конвертация сотых долей/kPa в Bar) и температура по 4 колесам (ПЛ, ПР, ЗЛ, ЗР).
  * **ВВБ (BMS)**: Напряжение, ток, здоровье (SOH), остаток кВт·ч, разбаланс ячеек (мВ), макс. мощности заряда/разряда.
  * **Привод и Климат**: Температура мотора, инвертора, потребляемая мощность климатической установки.
  * **Кузов и Свет**: Статусы ремней безопасности, дворников, фар, дверей, капота, багажника и лючка зарядки.

### Б. Оптимизация карты поездок (`TripsActivity.kt` & `TripMapActivity.kt`)
* **Отрисовка OsmDroid**:
  * Толщина линий полигона (`strokeWidth`) уменьшена с громоздких `10dp` до аккуратных `4dp`.
  * Устранена проблема «заколыцовывания»/заливки полигона: удалена установка `segmentPolyline.color = color` (оставлена точечная настройка `outlinePaint.color`), исключающая превращение трека в закрытую фигуру.
* **Фильтрация GPS-данных**:
  * Внедрена жесткая фильтрация вырожденных нулевых координат (`lat/lon == 0.0`).
  * Добавлена обязательная временная сортировка `.sortedBy { it.ts }`.
  * Реализовано сглаживание аномальных GPS-выбросов (отсечение сегментов со скоростью перемещения более 288 км/ч).
  * Исправлены проблемы приведения типов в математических формулах расстояния и скорости (`Double`/`Float`).

---

## 3. Актуальный исходный код критических компонентов

### `BydAutoHelper.kt`
```kotlin
package com.ar.bydlauncher

import android.content.Context
import android.hardware.bydauto.ac.AbsBYDAutoAcListener
import android.hardware.bydauto.bodywork.AbsBYDAutoBodyworkListener
import android.hardware.bydauto.charging.AbsBYDAutoChargingListener
import android.hardware.bydauto.doorlock.AbsBYDAutoDoorLockListener
import android.hardware.bydauto.doormirror.AbsBYDAutoRearViewMirrorListener
import android.hardware.bydauto.energy.AbsBYDAutoEnergyListener
import android.hardware.bydauto.engine.AbsBYDAutoEngineListener
import android.hardware.bydauto.gearbox.AbsBYDAutoGearboxListener
import android.hardware.bydauto.instrument.AbsBYDAutoInstrumentListener
import android.hardware.bydauto.light.AbsBYDAutoLightListener
import android.hardware.bydauto.motor.AbsBYDAutoMotorListener
import android.hardware.bydauto.pm2p5.AbsBYDAutoPM2p5Listener
import android.hardware.bydauto.power.AbsBYDAutoPowerListener
import android.hardware.bydauto.radar.AbsBYDAutoRadarListener
import android.hardware.bydauto.safetybelt.AbsBYDAutoSafetyBeltListener
import android.hardware.bydauto.speed.AbsBYDAutoSpeedListener
import android.hardware.bydauto.tyre.AbsBYDAutoTyreListener
import android.util.Log

object BydAutoHelper {

    private const val TAG = "BydAutoHelper"

    var isInitialized = false
        private set

    val energyListener = object : AbsBYDAutoEnergyListener() {}
    val chargingListener = object : AbsBYDAutoChargingListener() {}
    val acListener = object : AbsBYDAutoAcListener() {}
    val bodyworkListener = object : AbsBYDAutoBodyworkListener() {}
    val doorLockListener = object : AbsBYDAutoDoorLockListener() {}
    val mirrorListener = object : AbsBYDAutoRearViewMirrorListener() {}
    val tyreListener = object : AbsBYDAutoTyreListener() {}
    val lightListener = object : AbsBYDAutoLightListener() {}
    val speedListener = object : AbsBYDAutoSpeedListener() {}
    val instrumentListener = object : AbsBYDAutoInstrumentListener() {}
    val powerListener = object : AbsBYDAutoPowerListener() {}
    val engineListener = object : AbsBYDAutoEngineListener() {}
    val motorListener = object : AbsBYDAutoMotorListener() {}
    val gearboxListener = object : AbsBYDAutoGearboxListener() {}
    val pm2p5Listener = object : AbsBYDAutoPM2p5Listener() {}
    val safetyBeltListener = object : AbsBYDAutoSafetyBeltListener() {}
    val radarListener = object : AbsBYDAutoRadarListener() {}

    fun init(context: Context) {
        try {
            isInitialized = true
            Log.d(TAG, "BydAutoHelper успешно проинициализирован")
        } catch (t: Throwable) {
            Log.e(TAG, "Ошибка инициализации BydAutoHelper: ${t.message}")
        }
    }
}
```

---

## 4. Заметки для следующего шага разработки

1. **Интеграция с `BydBinderHelper`**:
   * Передать созданные слушатели из `BydAutoHelper` в точки регистрации системных сервисов ГУ при старте приложения (`BootReceiver` / `BydBackgroundService`).
2. **Расширение UI Виджетов главного экрана**:
   * Настроить реактивную трансляцию данных скорости, передач КПП (`P/R/N/D`) и заряда ВВБ на виджеты рабочего стола лаунчера и в оверлей `CaptionMaskOverlay`.
3. **Сохранение структуры проекта**:
   * Все исправления компиляции проверены и собраны без ошибок (`Build Successful`).
```

Все изменения успешно внедрены и зафиксированы. Можете смело использовать этот документ как контекст для продолжения работы в следующей сессии! На каком функционале лаунчера сконцентрируемся дальше?