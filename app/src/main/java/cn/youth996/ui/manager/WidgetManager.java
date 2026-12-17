package cn.youth996.ui.manager;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

/**
 * Менеджер виджетов рабочего стола
 *
 * Описание:
 * 1. Централизованное управление виджетами
 * 2. Виджет часов (текущее время)
 * 3. Виджет батареи (уровень заряда)
 * 4. Виджет погоды (заготовка)
 * 5. Виджет быстрых настроек (Wi-Fi, Bluetooth и др.)
 *
 * Реализация:
 * - Хранение экземпляров в HashMap
 * - Единый абстрактный базовый класс
 * - Независимое обновление каждого виджета
 * - Пакетное обновление всех виджетов
 *
 * Список виджетов:
 * - clock: часы
 * - battery: батарея
 * - weather: погода
 * - quick_settings: быстрые настройки
 *
 * @author Andriuscha & AI
 */
public class WidgetManager {

    // ==================== Поля класса ====================
    /** Контекст приложения для доступа к ресурсам и создания View */
    private Context context;

    /** Таблица виджетов (ID -> экземпляр) */
    private Map<String, Widget> widgets;

    /**
     * Конструктор:
     *
     * Инициализирует менеджер виджетов,
     * создаёт таблицу соответствий
     * и регистрирует встроенные виджеты
     *
     * @param context контекст
     */
    public WidgetManager(Context context) {
        this.context = context;
        // Создаём HashMap виджетов
        this.widgets = new HashMap<>();
        // Инициализируем все виджеты
        initializeWidgets();
    }

    /**
     * Создаёт и регистрирует все встроенные виджеты:
     *
     * часы, батарея, погода и быстрые настройки
     * (единая точка регистрации)
     */
    private void initializeWidgets() {
        // Регистрируем виджет часов
        widgets.put("clock", new ClockWidget(context));
        // Регистрируем виджет батареи
        widgets.put("battery", new BatteryWidget(context));
        // Регистрируем виджет погоды
        widgets.put("weather", new WeatherWidget(context));
        // Регистрируем виджет быстрых настроек
        widgets.put("quick_settings", new QuickSettingsWidget(context));
    }

    /**
     * Возвращает View виджета по его ID
     *
     * (или null, если виджет не найден)
     * (безопасная проверка)
     *
     * @param widgetId идентификатор виджета
     * @return View виджета или null
     */
    public View getWidgetView(String widgetId) {
        // Получаем виджет из HashMap
        Widget widget = widgets.get(widgetId);
        // Возвращаем View виджета
        return widget != null ? widget.getView() : null;
    }

    /**
     * Обновляет указанный виджет
     *
     * Вызывает метод update() виджета
     * для актуализации отображаемых данных
     *
     * @param widgetId идентификатор виджета
     */
    public void updateWidget(String widgetId) {
        // Получаем виджет
        Widget widget = widgets.get(widgetId);
        // Если существует — обновляем
        if (widget != null) {
            widget.update();
        }
    }

    /**
     * Обновляет все зарегистрированные виджеты
     *
     * Перебирает все виджеты и вызывает update()
     * для общего обновления данных
     * (пакетное обновление)
     */
    public void updateAllWidgets() {
        // Перебираем все виджеты
        for (Widget widget : widgets.values()) {
            // Обновляем каждый виджет
            widget.update();
        }
    }

    /**
     * Абстрактный базовый класс виджета
     *
     * Задаёт единый интерфейс getView() и update()
     * для всех конкретных виджетов
     * (общее наследование)
     */
    private static abstract class Widget {
        /** Контекст приложения */
        protected Context context;

        /** Корневой View виджета */
        protected View view;

        /**
         * Конструктор:
         *
         * Инициализирует виджет
         *
         * @param context контекст
         */
        public Widget(Context context) {
            this.context = context;
        }

        /**
         * Возвращает View виджета по его ID
         *
         * @return корневой View виджета
         */
        public abstract View getView();

        /**
         * Обновляет виджет
         *
         * Актуализирует данные и отображение
         */
        public abstract void update();
    }

    /**
     * Виджет часов
     *
     * Отображает текущие время и дату
     * в 24-часовом формате
     * с локализованной датой
     */
    private static class ClockWidget extends Widget {
        /** Текст времени */
        private TextView timeView;

        /** Текст даты */
        private TextView dateView;

        /**
         * Конструктор:
         *
         * @param context контекст
         */
        public ClockWidget(Context context) {
            super(context);
        }

        /**
         * Возвращает View виджета часов:
         *
         * вертикальный контейнер с временем (48sp) и датой (16sp)
         * (ленивое создание)
         *
         * @return View виджета часов
         */
        @Override
        public View getView() {
            // Ленивое создание View
            if (view == null) {
                // Вертикальный контейнер
                view = new LinearLayout(context);
                ((LinearLayout) view).setOrientation(LinearLayout.VERTICAL);
                // Внутренние отступы
                view.setPadding(32, 32, 32, 32);

                // Текст времени
                timeView = new TextView(context);
                // Размер шрифта времени 48sp
                timeView.setTextSize(48);
                // Тёмно-серый цвет текста
                timeView.setTextColor(0xFF212121);

                // Текст даты
                dateView = new TextView(context);
                // Размер шрифта даты 16sp
                dateView.setTextSize(16);
                // Серый цвет текста даты
                dateView.setTextColor(0xFF757575);

                // Добавляем в контейнер
                ((LinearLayout) view).addView(timeView);
                ((LinearLayout) view).addView(dateView);
            }
            return view;
        }

        /**
         * Обновляет время и дату:
         *
         * форматирует текущее время
         * и обновляет текстовые поля
         */
        @Override
        public void update() {
            // Получаем текущий Calendar
            Calendar calendar = Calendar.getInstance();

            java.text.SimpleDateFormat timeFormat =
                new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());

            java.text.SimpleDateFormat dateFormat =
                new java.text.SimpleDateFormat("d MMMM yyyy, EEEE", new java.util.Locale("ru"));

            timeView.setText(timeFormat.format(calendar.getTime()));
            dateView.setText(dateFormat.format(calendar.getTime()));
        }
    }

    /**
     * Виджет батареи
     *
     * Отображает текущий уровень и статус заряда:
     * Поддерживает отображение нескольких состояний:
     * - заряжается (синий)
     * - заряжен (зелёный)
     * - от батареи (цвет по уровню)
     */
    private static class BatteryWidget extends Widget {
        /** Текст уровня заряда */
        private TextView batteryLevel;

        /** Текст статуса заряда */
        private TextView batteryStatus;

        /**
         * Конструктор:
         *
         * @param context контекст
         */
        public BatteryWidget(Context context) {
            super(context);
        }

        /**
         * Возвращает View виджета батареи:
         *
         * вертикальный контейнер с временем (48sp) и датой (16sp)
         * (ленивое создание)
         *
         * @return View виджета батареи
         */
        @Override
        public View getView() {
            // Ленивое создание View
            if (view == null) {
                // Вертикальный контейнер
                view = new LinearLayout(context);
                ((LinearLayout) view).setOrientation(LinearLayout.VERTICAL);
                // Внутренние отступы
                view.setPadding(32, 32, 32, 32);

                // Текст уровня заряда
                batteryLevel = new TextView(context);
                // Размер шрифта 32sp
                batteryLevel.setTextSize(32);
                // Начальный цвет зелёный
                batteryLevel.setTextColor(0xFF4CAF50);

                // Создаём текст статуса
                batteryStatus = new TextView(context);
                // Размер шрифта статуса 14sp
                batteryStatus.setTextSize(14);
                // Серый цвет текста статуса
                batteryStatus.setTextColor(0xFF757575);

                // Добавляем в контейнер
                ((LinearLayout) view).addView(batteryLevel);
                ((LinearLayout) view).addView(batteryStatus);
            }
            return view;
        }

        /**
         * Обновляет состояние батареи
         *
         * через системный broadcast ACTION_BATTERY_CHANGED
         * и обновляет отображение
         * (уровень и статус)
         */
        @Override
        public void update() {
            // Фильтр Intent батареи
            IntentFilter intentFilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            // Получаем текущее состояние батареи
            Intent batteryStatus = context.registerReceiver(null, intentFilter);

            // Проверяем валидность Intent
            if (batteryStatus != null) {
                // Уровень заряда
                int level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                // Шкала заряда
                int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                // Статус заряда
                int status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1);

                // Вычисляем процент заряда
                float batteryPct = level / (float) scale * 100;
                // Обновляем текст заряда
                batteryLevel.setText((int) batteryPct + "%");

                // Устанавливаем текст и цвет по статусу
                String statusText;
                if (status == BatteryManager.BATTERY_STATUS_CHARGING) {
                    statusText = "Зарядка";
                    batteryLevel.setTextColor(0xFF2196F3);
                } else if (status == BatteryManager.BATTERY_STATUS_FULL) {
                    statusText = "Заряжен";
                    batteryLevel.setTextColor(0xFF4CAF50);
                } else {
                    statusText = "Не заряжается";
                    // Ниже 20% — красный, иначе зелёный
                    if (batteryPct < 20) {
                        batteryLevel.setTextColor(0xFFF44336);
                    } else {
                        batteryLevel.setTextColor(0xFF4CAF50);
                    }
                }

                // Обновляем текст статуса
                this.batteryStatus.setText(statusText);
            }
        }
    }

    /**
     * Виджет погоды
     *
     * Заготовка для вывода актуальной погоды
     * (в текущей базовой реализации отображает заглушку)
     * (недоступно)
     */
    private static class WeatherWidget extends Widget {
        /** Текст температуры */
        private TextView temperature;

        /** Текст описания погоды */
        private TextView weatherInfo;

        /**
         * Конструктор:
         *
         * @param context контекст
         */
        public WeatherWidget(Context context) {
            super(context);
        }

        /**
         * Возвращает View виджета погоды:
         *
         * вертикальный контейнер с временем (48sp) и датой (16sp)
         * температура (32sp) и описание (14sp)
         *
         * @return View виджета погоды
         */
        @Override
        public View getView() {
            // Ленивое создание View
            if (view == null) {
                // Вертикальный контейнер
                view = new LinearLayout(context);
                ((LinearLayout) view).setOrientation(LinearLayout.VERTICAL);
                // Внутренние отступы
                view.setPadding(32, 32, 32, 32);

                // Текст температуры
                temperature = new TextView(context);
                // Размер шрифта температуры 32sp
                temperature.setTextSize(32);
                // Тёмно-серый цвет текста температуры
                temperature.setTextColor(0xFF212121);

                // Текст описания погоды
                weatherInfo = new TextView(context);
                // Размер шрифта описания 14sp
                weatherInfo.setTextSize(14);
                // Серый цвет текста описания
                weatherInfo.setTextColor(0xFF757575);

                // Добавляем в контейнер
                ((LinearLayout) view).addView(temperature);
                ((LinearLayout) view).addView(weatherInfo);
            }
            return view;
        }

        /**
         * Обновление информации о погоде
         *
         * (зарезервировано под подключение реального источника данных,
         * (зарезервировано под подключение реального источника данных)
         * (недоступно)
         */
        @Override
        public void update() {
            temperature.setText("--°C");
            weatherInfo.setText("Нет данных о погоде");
        }
    }

    /**
     * (точка расширения)
     *
     * Виджет быстрых настроек:
     * быстрый доступ к переключателям Wi-Fi, Bluetooth, GPS
     * в горизонтальном макете
     */
    private static class QuickSettingsWidget extends Widget {
        /** Контейнер кнопок */
        private LinearLayout buttonsContainer;

        /**
         * Конструктор:
         *
         * @param context контекст
         */
        public QuickSettingsWidget(Context context) {
            super(context);
        }

        /**
         * Возвращает View быстрых настроек:
         *
         * горизонтальный контейнер с тремя кнопками (Wi-Fi, Bluetooth, GPS)
         * (быстрый доступ)
         *
         * @return View виджета быстрых настроек
         */
        @Override
        public View getView() {
            // Ленивое создание View
            if (view == null) {
                // Горизонтальный контейнер
                view = new LinearLayout(context);
                ((LinearLayout) view).setOrientation(LinearLayout.HORIZONTAL);
                // Внутренние отступы
                view.setPadding(32, 32, 32, 32);

                addQuickButton("Wi-Fi", android.R.drawable.ic_menu_share);
                addQuickButton("Bluetooth", android.R.drawable.ic_menu_share);
                addQuickButton("GPS", android.R.drawable.ic_menu_share);
            }
            return view;
        }

        /**
         * Добавляет кнопку быстрого действия
         *
         * с иконкой и подписью
         * в общий контейнер
         *
         * @param label   подпись кнопки
         * @param iconRes ресурс иконки
         */
        private void addQuickButton(String label, int iconRes) {
            // ImageButton
            android.widget.ImageButton button = new android.widget.ImageButton(context);
            // Иконка кнопки
            button.setImageResource(iconRes);
            // Размер кнопки
            button.setLayoutParams(new LinearLayout.LayoutParams(96, 96));

            // Подпись кнопки
            android.widget.TextView labelView = new TextView(context);
            // Текст подписи
            labelView.setText(label);
            // Выравнивание по центру
            labelView.setGravity(android.view.Gravity.CENTER);

            // Контейнер элемента
            LinearLayout itemContainer = new LinearLayout(context);
            // Вертикальная ориентация
            itemContainer.setOrientation(LinearLayout.VERTICAL);
            // Добавляем кнопку
            itemContainer.addView(button);
            // Добавляем подпись
            itemContainer.addView(labelView);

            // Добавляем в общий контейнер
            ((LinearLayout) view).addView(itemContainer);
        }

        /**
         * Обновляет состояние быстрых настроек
         *
         * (зарезервировано под подключение реального источника данных,
         * (зарезервировано для опроса реальных переключателей)
         */
        @Override
        public void update() {
            // Зарезервировано
        }
    }
}
