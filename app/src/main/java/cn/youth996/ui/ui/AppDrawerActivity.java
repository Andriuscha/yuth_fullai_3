package cn.youth996.ui.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import cn.youth996.ui.R;
import cn.youth996.ui.adapter.AppDrawerAdapter;
import cn.youth996.ui.core.AppCache;
import cn.youth996.ui.core.AppInfo;

/**
 * Activity меню всех приложений (App Drawer)
 *
 * Описание:
 * 1. Отображает все запускаемые приложения системы
 * 2. Поддерживает поиск и фильтрацию по названию
 * 3. Сетка из 5 колонок на базе RecyclerView
 * 4. Плавная анимация появления и закрытия
 * 5. Запуск приложения по нажатию на иконку
 * 6. Просмотр информации по долгому нажатию
 *
 * Компоновка:
 * - Сверху: строка поиска и кнопки (Назад, Закрыть)
 * - Основная часть: сетка приложений (5 колонок)
 *
 * @author Andriuscha & AI
 */
public class AppDrawerActivity extends AppCompatActivity {

    // ==================== Поля и компоненты интерфейса ====================
    /** Контейнер меню приложений */
    private LinearLayout drawerContainer;

    /** RecyclerView списка приложений */
    private RecyclerView appsRecyclerView;

    /** Поле поиска */
    private EditText searchBox;

    /** Кнопка «Закрыть» */
    private ImageButton closeButton;

    /** Кнопка «Домой» */
    private ImageButton homeButton;

    // ==================== Управление данными ====================
    /** Полный список установленных приложений */
    private List<AppInfo> allApps = new ArrayList<>();

    /** Отфильтрованный список приложений */
    private List<AppInfo> filteredApps = new ArrayList<>();

    /** Адаптер списка приложений */
    private AppDrawerAdapter adapter;

    /**
     * Инициализация Activity при создании
     *
     * Инициализация Activity при создании:
     * 1. Настройка флагов окна
     * 2. Вызов super.onCreate
     * 3. Установка разметки activity_app_drawer
     * 4. Поиск View-компонентов
     * 5. Загрузка списка приложений
     * 6. Настройка RecyclerView
     * 7. Назначение обработчиков нажатий
     * 8. Запуск анимации появления
     *
     * @param savedInstanceState сохранённое состояние Activity
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Разметка (окно полноэкранное прозрачное с затемнением, окно по центру)
        setContentView(R.layout.activity_app_drawer);

        // Инициализация View
        initViews();
        // Настройка RecyclerView (сначала адаптер, затем асинхронное заполнение из кэша/фона)
        setupRecyclerView();
        // Загрузка всех приложений
        loadApps();
        // Назначение обработчиков
        setupClickListeners();
        // Анимация появления
        animateIn();
    }

    /**
     * Инициализация View-элементов из разметки:
     *
     * контейнер, список, поиск и кнопки
     * (поиск по ID)
     */
    private void initViews() {
        // Контейнер
        drawerContainer = findViewById(R.id.drawer_container);
        // RecyclerView списка приложений
        appsRecyclerView = findViewById(R.id.apps_recycler_view);
        // Поле поиска
        searchBox = findViewById(R.id.search_box);
        // Кнопка закрытия
        closeButton = findViewById(R.id.close_button);
        // Кнопка «Домой»
        homeButton = findViewById(R.id.home_button);
    }

    /**
     * (LAUNCHER Activity), сортирует по названию
     *
     * и формирует список AppInfo:
     * - исключает само приложение лаунчера
     * - оставляет только приложения с иконкой запуска
     *
     * Правила фильтрации:
     * - исключаем сам лаунчер
     * - только приложения с иконкой
     */
    private void loadApps() {
        AppCache.loadAsync(this, false, apps -> {
            if (isDestroyed() || isFinishing()) {
                return;
            }
            allApps.clear();
            allApps.addAll(apps);
            String query = searchBox != null ? searchBox.getText().toString() : "";
            filterApps(query);
        });
    }

    /**
     * Настраивает RecyclerView:
     *
     * создаёт адаптер и сетку из 5 колонок
     * (GridLayoutManager)
     * для отображения приложений
     */
    private void setupRecyclerView() {
        // Создаём адаптер
        adapter = new AppDrawerAdapter(filteredApps, this);
        // Настраиваем GridLayoutManager (5 колонок)
        appsRecyclerView.setLayoutManager(new GridLayoutManager(this, 5));
        // Назначаем адаптер
        appsRecyclerView.setAdapter(adapter);
    }

    /**
     * Назначает обработчики нажатий
     *
     * для кнопок закрытия, «Домой» и поля поиска
     * (управление меню)
     */
    private void setupClickListeners() {
        // Закрытие при нажатии на затемнённую область вне окна
        View drawerRoot = findViewById(R.id.drawer_root);
        if (drawerRoot != null) {
            drawerRoot.setOnClickListener(v -> animateOut());
        }

        // Кнопка «Закрыть»
        closeButton.setOnClickListener(v -> animateOut());

        // Кнопка «Домой» — возврат на главный экран
        homeButton.setOnClickListener(v -> {
            // Анимация закрытия
            animateOut();
            // Задержка 300 мс перед возвратом на главный экран
            new android.os.Handler().postDelayed(() -> {
                // Создаём Intent рабочего стола
                Intent intent = new Intent(Intent.ACTION_MAIN);
                intent.addCategory(Intent.CATEGORY_HOME);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                // Запускаем рабочий стол
                startActivity(intent);
            }, 300);
        });

        // Обработка потери фокуса полем поиска
        searchBox.setOnFocusChangeListener((v, hasFocus) -> {
            // Если при потере фокуса строка пуста — показываем все приложения
            if (!hasFocus) {
                String query = searchBox.getText().toString();
                filterApps(query);
            }
        });
    }

    /**
     * Фильтрует список приложений по поисковому запросу
     *
     * без учёта регистра
     * и обновляет адаптер
     * (поиск в реальном времени)
     * (обновление отображения)
     *
     * @param query поисковый запрос
     */
    private void filterApps(String query) {
        // Очищаем отфильтрованный список
        filteredApps.clear();

        // Если запрос пуст — показываем все приложения
        if (query == null || query.isEmpty()) {
            filteredApps.addAll(allApps);
        } else {
            // Перебираем все приложения и ищем совпадения
            for (AppInfo app : allApps) {
                // Приводим к нижнему регистру для поиска без учёта регистра
                if (app.label.toLowerCase().contains(query.toLowerCase())) {
                    filteredApps.add(app);
                }
            }
        }

        // Уведомляем адаптер об изменении данных
        adapter.notifyDataSetChanged();
    }

    /**
     * Воспроизводит анимацию появления:
     *
     * плавное увеличение и проявление
     * за 300 мс с DecelerateInterpolator
     * (гладкое открытие)
     *
     * Параметры анимации:
     * - Alpha: 0.0 -> 1.0
     * - Масштаб / смещение
     */
    private void animateIn() {
        // Начальное состояние: масштабирование по центру и проявление
        drawerContainer.setAlpha(0f);
        drawerContainer.setScaleX(0.92f);
        drawerContainer.setScaleY(0.92f);

        // Создаём AnimatorSet
        AnimatorSet animatorSet = new AnimatorSet();
        // Анимация прозрачности (появление)
        ObjectAnimator alphaAnim = ObjectAnimator.ofFloat(drawerContainer, "alpha", 0f, 1f);
        // Анимация масштаба
        ObjectAnimator scaleXAnim = ObjectAnimator.ofFloat(drawerContainer, "scaleX", 0.92f, 1f);
        ObjectAnimator scaleYAnim = ObjectAnimator.ofFloat(drawerContainer, "scaleY", 0.92f, 1f);

        // Запускаем анимации одновременно
        animatorSet.playTogether(alphaAnim, scaleXAnim, scaleYAnim);
        // Длительность 300 мс
        animatorSet.setDuration(300);
        // Плавное замедление к концу
        animatorSet.setInterpolator(new android.view.animation.DecelerateInterpolator());
        // Старт анимации
        animatorSet.start();
    }

    /**
     * Воспроизводит анимацию закрытия:
     *
     * уменьшение и затухание за 300 мс
     * с AccelerateInterpolator,
     * после чего закрывает Activity
     * (плавное скрытие)
     *
     * Параметры анимации:
     * - Alpha: 1.0 -> 0.0
     * - Масштаб / смещение
     */
    private void animateOut() {
        // Создаём AnimatorSet
        AnimatorSet animatorSet = new AnimatorSet();
        // Анимация прозрачности (исчезновение)
        ObjectAnimator alphaAnim = ObjectAnimator.ofFloat(drawerContainer, "alpha", 1f, 0f);
        // Анимация масштаба (уменьшение)
        ObjectAnimator scaleXAnim = ObjectAnimator.ofFloat(drawerContainer, "scaleX", 1f, 0.92f);
        ObjectAnimator scaleYAnim = ObjectAnimator.ofFloat(drawerContainer, "scaleY", 1f, 0.92f);

        // Запускаем анимации одновременно
        animatorSet.playTogether(alphaAnim, scaleXAnim, scaleYAnim);
        // Длительность 300 мс
        animatorSet.setDuration(300);
        // Ускорение к концу
        animatorSet.setInterpolator(new android.view.animation.AccelerateInterpolator());

        // Слушатель окончания анимации
        animatorSet.addListener(new AnimatorListenerAdapter() {
            /**
             * Вызывается по завершении анимации:
             *
             * закрывает Activity и отменяет системный переход
             * (плавное закрытие)
             *
             * @param animation завершённая анимация
             */
            @Override
            public void onAnimationEnd(Animator animation) {
                // Закрываем Activity
                finish();
                // Отключаем стандартный переход Activity
                overridePendingTransition(0, 0);
            }
        });

        // Старт анимации
        animatorSet.start();
    }

    /**
     * Обработка кнопки «Назад»:
     *
     * запускает анимацию закрытия
     * вместо мгновенного закрытия
     * (плавный выход)
     */
    @Override
    public void onBackPressed() {
        // Анимация закрытия
        animateOut();
    }
}
