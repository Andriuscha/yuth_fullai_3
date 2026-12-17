package cn.youth996.ui.core;

import android.graphics.drawable.Drawable;
import android.content.Intent;

/**
 * Модель данных приложения
 *
 * Описание:
 * 1. Хранит базовые сведения о приложении
 * 2. Содержит иконку, название и способ запуска
 * 3. Поддерживает сравнение и вычисление hashCode
 *
 * Поля:
 * - label: отображаемое название
 * - packageName: имя пакета (уникальный идентификатор)
 * - className: имя главного Activity
 * - icon: иконка приложения
 * - intent: Intent для запуска
 * - isSystemApp: флаг системного приложения
 *
 * Использование:
 * - Иконки рабочего стола
 * - Меню всех приложений
 * - Список недавних приложений
 * - Поиск и фильтрация приложений
 *
 * @author Andriuscha & AI
 */
public class AppInfo {

    // ==================== Поля данных ====================
    /** Отображаемое название приложения */
    public String label;

    /** Имя пакета — уникальный идентификатор Android-приложения */
    public String packageName;

    /** Полное имя главного Activity */
    public String className;

    /** Иконка приложения (Drawable) */
    public Drawable icon;

    /** Intent запуска приложения */
    public Intent intent;

    /** Признак системного приложения */
    public boolean isSystemApp = false;

    /**
     * Сравнение двух объектов на равенство
     *
     * Правила:
     * 1. Если одна и та же ссылка — true
     * 2. Если null или другой класс — false
     * 3. Сравнение по packageName
     *
     * @param obj объект для сравнения
     * @return true при равенстве, иначе false
     */
    @Override
    public boolean equals(Object obj) {
        // Та же ссылка — сразу true
        if (this == obj) return true;

        // Null или другой тип — false
        if (obj == null || getClass() != obj.getClass()) return false;

        // Приведение к AppInfo для сравнения
        AppInfo appInfo = (AppInfo) obj;

        // Сравниваем packageName с проверкой на null
        // Если текущий packageName не null, сравниваем через equals
        // Если текущий packageName null, второй тоже должен быть null
        return packageName != null ? packageName.equals(appInfo.packageName) : appInfo.packageName == null;
    }

    /**
     * Вычисление хэш-кода объекта
     *
     * Вычисляется на основе packageName
     * для использования в HashMap, HashSet и т.д.
     *
     * Правила:
     * - Если packageName != null, возвращает его hashCode
     * - Если packageName == null, возвращает 0
     *
     * @return хэш-код объекта
     */
    @Override
    public int hashCode() {
        // Если packageName != null, возвращаем его hashCode
        // Если packageName == null, возвращаем 0
        return packageName != null ? packageName.hashCode() : 0;
    }
}
