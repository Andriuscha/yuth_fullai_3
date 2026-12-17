package cn.youth996.ui.adapter;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import cn.youth996.ui.R;
import cn.youth996.ui.core.AppInfo;
import cn.youth996.ui.core.DesktopCardSettings;
import cn.youth996.ui.core.FloatingWindowManager;
import cn.youth996.ui.core.MainActivity;
import cn.youth996.ui.core.PipDisplayManager;

/**
 * Адаптер списка приложений в меню всех приложений
 *
 * Описание:
 * 1. Привязка данных и переиспользование View в RecyclerView
 * 2. Отображение и обновление элементов списка
 * 3. Обработка коротких и длинных нажатий
 * 4. Плавная прокрутка с переиспользованием элементов
 *
 * Методы RecyclerView.Adapter:
 * - onCreateViewHolder: создание нового ViewHolder
 * - onBindViewHolder: привязка данных к View
 * - getItemCount: число элементов
 * - переиспользование скрывшихся View
 *
 * @author Andriuscha & AI
 */
public class AppDrawerAdapter extends RecyclerView.Adapter<AppDrawerAdapter.AppViewHolder> {

    // ==================== Поля класса ====================
    /** Список приложений */
    private List<AppInfo> apps;

    /** Контекст приложения */
    private Context context;

    /** LayoutInflater для раздувания XML-разметки */
    private LayoutInflater inflater;

    /**
     * Конструктор:
     *
     * Конструктор адаптера: сохраняет список приложений, контекст
     * и инициализирует LayoutInflater
     *
     * @param apps список приложений
     * @param context контекст
     */
    public AppDrawerAdapter(List<AppInfo> apps, Context context) {
        this.apps = apps;
        this.context = context;
        this.inflater = LayoutInflater.from(context);
    }

    /**
     * Создаёт ViewHolder:
     *
     * загружает разметку item_app_drawer
     * и оборачивает в AppViewHolder
     * (вызывается RecyclerView)
     *
     * @param parent   родительская группа View
     * @param viewType тип элемента
     * @return созданный ViewHolder
     */
    @NonNull
    @Override
    public AppViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        // Раздуваем разметку элемента списка
        View view = inflater.inflate(R.layout.item_app_drawer, parent, false);
        // Создаём и возвращаем ViewHolder
        return new AppViewHolder(view);
    }

    /**
     * Привязывает данные к ViewHolder
     *
     * по указанной позиции
     * через ViewHolder.bind
     * (вызывается RecyclerView)
     *
     * @param holder   ViewHolder элемента
     * @param position позиция в списке
     */
    @Override
    public void onBindViewHolder(@NonNull AppViewHolder holder, int position) {
        // Получаем данные приложения по позиции
        AppInfo appInfo = apps.get(position);
        // Привязываем данные к View
        holder.bind(appInfo);
    }

    /**
     * Возвращает общее число элементов в списке
     *
     * для расчёта прокрутки RecyclerView
     * (количество приложений)
     *
     * @return число элементов
     */
    @Override
    public int getItemCount() {
        return apps.size();
    }

    /**
     * ViewHolder элемента списка приложений:
     *
     * управляет иконкой, названием
     * и обработчиками нажатий
     */
    class AppViewHolder extends RecyclerView.ViewHolder {

        // ==================== Компоненты View ====================
        /** Контейнер элемента списка */
        private LinearLayout container;

        /** Иконка приложения */
        private ImageView iconView;

        /** Название приложения */
        private TextView labelView;

        /**
         * Конструктор:
         *
         * Находит дочерние View в иерархии элемента списка
         * 4. Плавная анимация появления и закрытия
         *
         * @param itemView корневой View элемента
         */
        public AppViewHolder(@NonNull View itemView) {
            super(itemView);
            // Контейнер элемента
            container = itemView.findViewById(R.id.app_item_container);
            // Иконка приложения
            iconView = itemView.findViewById(R.id.app_icon);
            // Подпись приложения
            labelView = itemView.findViewById(R.id.app_label);
        }

        /**
         * Привязывает данные приложения к элементу:
         *
         * задаёт иконку, название и слушатели нажатий
         * (клик и долгое нажатие)
         *
         * @param appInfo модель приложения
         */
        public void bind(final AppInfo appInfo) {
            // Устанавливаем иконку
            iconView.setImageDrawable(appInfo.icon);
            // Устанавливаем название
            labelView.setText(appInfo.label);

            // Клик — запуск приложения
            container.setOnClickListener(v -> {
                // Проверяем валидность Intent
                if (appInfo.intent != null) {
                    // В режиме PiP карты/музыки возвращаемся на стол и открываем в окне PiP
                    if (isDesktopPipPackage(appInfo.packageName)) {
                        openOnDesktopPip(appInfo.packageName);
                        return;
                    }
                    // Запуск Activity через контекст
                    context.startActivity(appInfo.intent);
                }
            });

            // Долгое нажатие — диалог с информацией о приложении
            container.setOnLongClickListener(v -> {
                // Показываем диалог информации о приложении
                showAppInfo(appInfo);
                return true;
            });
        }

        /**
         * Проверяет, включён ли режим PiP для данного приложения (карта/музыка)
         */
        private boolean isDesktopPipPackage(String packageName) {
            boolean musicPip = DesktopCardSettings.isMusicPipMode(context)
                    && packageName.equals(DesktopCardSettings.getMusicPackage(context));
            boolean mapPip = FloatingWindowManager.isMapPipMode(context)
                    && packageName.equals(FloatingWindowManager.getMapPackage(context));
            return musicPip || mapPip;
        }

        /** Возвращается на рабочий стол и открывает приложение в окне PiP */
        private void openOnDesktopPip(String packageName) {
            Intent intent = new Intent(context, MainActivity.class);
            intent.putExtra(PipDisplayManager.EXTRA_PIP_PACKAGE, packageName);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            context.startActivity(intent);
            if (context instanceof Activity) {
                ((Activity) context).finish();
            }
        }

        /**
         * Показывает диалог с информацией о приложении
         *
         * при долгом нажатии на иконку:
         * название, пакет и действия
         *
         * @param appInfo модель приложения
         */
        private void showAppInfo(AppInfo appInfo) {
            // Создаём AlertDialog.Builder
            android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(context);
            // Заголовок диалога — название приложения
            builder.setTitle(appInfo.label);
            // Содержимое — имя пакета
            builder.setMessage("Пакет: " + appInfo.packageName);
            builder.setPositiveButton("Открыть", (dialog, which) -> {
                if (appInfo.intent != null) {
                    context.startActivity(appInfo.intent);
                }
            });
            builder.setNeutralButton("В окне PiP", (dialog, which) -> {
                Intent intent = new Intent(context, MainActivity.class);
                intent.putExtra(PipDisplayManager.EXTRA_PIP_PACKAGE, appInfo.packageName);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                context.startActivity(intent);
                if (context instanceof Activity) {
                    ((Activity) context).finish();
                }
            });
            builder.setNegativeButton("Отмена", null);
            builder.show();
        }
    }
}
