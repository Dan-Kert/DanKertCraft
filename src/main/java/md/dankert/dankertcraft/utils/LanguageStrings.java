package md.dankert.dankertcraft.utils;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import md.dankert.dankertcraft.config.ConfigManager;

/**
 * Система многоязычной поддержки (i18n) с поддержкой реактивного обновления.
 * Позволяет UI элементам "слушать" изменения языка через StringProperty binding.
 */
public class LanguageStrings {
    
    private static final Map<String, Map<String, String>> translations = new HashMap<>();
    private static final Set<String> missingKeysLogged = ConcurrentHashMap.newKeySet();
    
    // StringProperty для отслеживания смены языка
    private static final StringProperty currentLanguageProperty = 
        new SimpleStringProperty(ConfigManager.getInstance().getLanguage());
    
    static {
        // Русские переводы
        Map<String, String> ru = new HashMap<>();
        ru.put("app.title", "DanKertCraft Launcher");
        ru.put("home", "Главная");
        ru.put("settings", "Настройки");
        ru.put("about", "О программе");
        ru.put("play", "Играть");
        ru.put("install", "Установить");
        ru.put("uninstall", "Удалить");
        ru.put("delete_all_data", "Удалить все данные");
        ru.put("export", "Экспортировать");
        ru.put("import", "Импортировать");
        ru.put("theme", "Тема:");
        ru.put("theme.dark", "Тёмная");
        ru.put("theme.light", "Светлая");
        ru.put("language", "Язык:");
        ru.put("language.ru", "Русский");
        ru.put("language.en", "English");
        ru.put("ram", "ОЗУ (GB):");
        ru.put("username", "Ник:");
        ru.put("export.path", "Папка экспорта:");
        ru.put("autorun", "Запускать с Windows");
        ru.put("create.shortcut", "Создать ярлык");
        ru.put("delete.shortcut", "Удалить ярлык");
        ru.put("check.autorun", "Проверить автозапуск");
        ru.put("delete.all.data", "Удалить все данные");
        ru.put("notification.changed", "Изменено!");
        ru.put("notification.exported", "[ok] Экспортировано!");
        ru.put("notification.imported", "[ok] Импортировано!");
        ru.put("notification.language.changed", "[ok] Язык изменён...");
        ru.put("notification.deleted", "[ok] Удалено!");
        ru.put("notification.error", "[error] Ошибка!");
        ru.put("stats.launches", "ЗАПУСКИ");
        ru.put("stats.playtime", "ЧАСОВ ИГРЫ");
        ru.put("menu.all.title", "ВСЕ СБОРКИ");
        ru.put("menu.all.builds", "ПОЛНОЕ МЕНЮ СБОРОК");
        ru.put("game.name", "Имя:");
        ru.put("game.version", "Версия:");
        ru.put("game.size", "Размер:");
        ru.put("browser.title", "Выберите папку");
        ru.put("confirm.delete", "Вы уверены? Это удалит все данные!");
        ru.put("confirm.delete.title", "Подтверждение удаления");
        ru.put("confirm.delete.message", "Вы уверены, что хотите удалить эту сборку?");
        ru.put("confirm.delete.irreversible", "Это действие будет невозможно отменить!");
        ru.put("error.setup", "Ошибка при установке!");
        ru.put("error.launch", "Ошибка при запуске!");
        ru.put("close", "Закрыть");
        ru.put("cancel", "Отмена");
        ru.put("ok", "ОК");
        ru.put("button.ok", "ОК");
        ru.put("yes", "Да");
        ru.put("no", "Нет");
        ru.put("button.yes", "Да");
        ru.put("button.no", "Нет");
        ru.put("save", "Сохранить");
        ru.put("apply", "Применить");
        ru.put("settings.title", "Настройки лаунчера");
        ru.put("settings.header", "Параметры лаунчера и игры");
        ru.put("settings.assets", "Очистка ассетов");
        ru.put("settings.assets.desc", "Удаляет все загруженные ассеты и текстуры (кэш). Это не удалит сохранения игры.");
        ru.put("settings.java", "Управление Java");
        ru.put("settings.java.desc", "Удаляет скачанные Java Runtime, освобождая место на диске.");
        ru.put("settings.minecraft", "Параметры Minecraft");
        ru.put("settings.minecraft.desc", "Версия, тип мода и выделенная память");
        ru.put("settings.hide", "Скрытие окна при запуске");
        ru.put("settings.hide.desc", "Автоматически скрывает лаунчер при запуске игры");
        ru.put("settings.autorun", "Автозапуск");
        ru.put("settings.autorun.desc", "Включает запуск лаунчера при старте системы (автозагрузка).");
        ru.put("settings.shortcut", "Создание ярлыков");
        ru.put("settings.shortcut.desc", "Создать ярлыки на рабочем столе и в меню Пуск");
        ru.put("button.delete.assets", "Удалить ассеты");
        ru.put("button.delete.java", "Удалить Java Runtime");
        ru.put("button.delete.minecraft", "Удалить все сборки");
        ru.put("button.delete.data", "Удалить все данные");
        ru.put("button.export", "Экспортировать");
        ru.put("button.import", "Импортировать");
        ru.put("button.reload", "[refresh] Перезагрузить");
        ru.put("notification.assets.deleted", "Асеты успешно удалены");
        ru.put("notification.java.deleted", "Java Runtime успешно удалены");
        ru.put("notification.minecraft.deleted", "[ok] Сборки удалены успешно");
        ru.put("settings.cache", "Кэширование");
        ru.put("settings.cache.desc", "Кэширование версий игры всегда включено для быстрого доступа");
        ru.put("button.delete.cache", "Очистить кэш");
        ru.put("notification.cache.cleared", "Кэш успешно очищен");
        ru.put("notification.instance.deleted", "Сборка удалена");
        ru.put("notification.instance.deleted.content", "Сборка успешно удалена:");
        ru.put("settings.logwindow", "Показывать окно логов");
        ru.put("settings.logwindow.desc", "Открывать окно логов после завершения игры. По умолчанию отключено.");
        ru.put("settings.delete", "Удаление всех данных");
        ru.put("settings.delete.desc", "Полное удаление всех загруженных данных сборок, версий и конфигурации");
        ru.put("settings.delete.confirm", "Вы уверены?");
        ru.put("settings.delete.confirm.desc", "Это удалит ВСЕ данные сборок и версий\nДанное действие необратимо");
        ru.put("settings.minecraft.delete", "Удалить все сборки");
        ru.put("settings.export.all", "Экспортировать все сборки");
        ru.put("settings.export.path", "Выбор папки экспорта");
        ru.put("settings.export.path.desc", "Выберите папку, куда сохранять экспортированные сборки");
        ru.put("settings.language.title", "Язык интерфейса");
        ru.put("settings.language.desc", "Выберите язык интерфейса приложения.");
        ru.put("button.select.path", "Выбрать папку");
        ru.put("button.export.all", "Экспортировать");
        ru.put("button.select", "Выбрать");
        ru.put("notification.success", "[ok] Успешно");
        ru.put("notification.confirm", "Подтверждение");
        ru.put("notification.warning", "[warn] Внимание!");
        ru.put("confirm.proceed", "Продолжить?");
        ru.put("mod.title", "МОДИФИКАЦИИ");
        ru.put("mod.search.title", "ПОИСК МОДОВ");
        ru.put("mod.open.error", "Не удалось открыть папку: ");
        ru.put("mod.info", "Поддерживаемые форматы: .jar, .zip | Всего модов: ");
        ru.put("mod.downloads.text", " загрузок");
        ru.put("mod.more", " еще");
        ru.put("button.settings", "[wrench] Настройки");
        ru.put("button.export", "[export] Экспорт");
        ru.put("button.add.icon", "[add] Добавить свою иконку");
        ru.put("button.select.icon", "[folder] Выбрать иконку");
        ru.put("button.import", "[download] Импорт");
        ru.put("button.logs.copy", "[clipboard] Копировать логи");
        ru.put("button.crash.open", "[search] Открыть crash-report");
        ru.put("button.logs.clear", "[delete] Очистить логи");
        ru.put("button.cancel", "[close] Отмена");
        ru.put("label.ready", "Готов к игре");
        ru.put("label.status", "Игра запущена...");
        ru.put("label.nick.new", "Введите новый никнейм игрока:");
        ru.put("label.icon", "[image] Иконка сборки:");
        ru.put("label.name", "Название сборки:");
        ru.put("label.nickname", "Никнейм:");
        ru.put("label.memory", "Выделенная память (ГБ):");
        ru.put("label.java", "Версия Java:");
        ru.put("label.launcher", "[game] Менеджер установок");
        ru.put("label.launch.params", "ПАРАМЕТРЫ ЗАПУСКА");
        ru.put("label.install.params", "ОЗУ (ГБ):");
        ru.put("label.java.version", "Версия Java:");
        ru.put("label.version.not.selected", "НЕ ВЫБРАНА");
        ru.put("label.loader.fabric", "Загрузчик: Fabric");
        ru.put("label.version.info", "Версия не установлена или не выбрана!");
        ru.put("label.version.desc", "Сначала скачайте и запустите версию в главном меню,\nчтобы создать необходимые файлы для модов.");
        ru.put("label.searching", "Поиск...");
        ru.put("neoforge.versions.loading", "Загрузка версий NeoForge...");
        ru.put("neoforge.versions.error", "Не удалось загрузить версии NeoForge.");
        ru.put("forge.versions.loading", "Загрузка версий Forge...");
        ru.put("forge.versions.error", "Не удалось загрузить версии Forge.");
        ru.put("forge.versions.load.failed.log", "Не удалось загрузить версии Forge: %s");
        ru.put("neoforge.versions.load.failed.log", "Не удалось загрузить версии NeoForge: %s");
        ru.put("forge.metadata.empty", "Список версий Forge пуст.");
        ru.put("forge.coordinate.invalid", "Некорректная координата версии Forge.");
        ru.put("profile.arguments.unresolved.removed", "Удалены неразрешённые параметры JVM: %s");
        ru.put("profile.arguments.unresolved.one", "Не разрешён параметр JVM: %s");
        ru.put("forge.metadata.failed", "Не удалось получить список версий Forge.");
        ru.put("forge.promotions.failed", "Не удалось получить рекомендуемые версии Forge: %s");
        ru.put("forge.cache.stale", "Используется сохранённый список Forge; обновление не удалось: %s");
        ru.put("forge.cache.write", "Не удалось сохранить список версий Forge: %s");
        ru.put("forge.unsupported", "Forge поддерживает Minecraft начиная с %2$s (выбрано %1$s).");
        ru.put("forge.version.none", "Для Minecraft %s не найдена версия Forge.");
        ru.put("forge.version.mismatch", "Версия Forge %s не подходит для Minecraft %s.");
        ru.put("forge.version.invalid", "Некорректная версия Forge.");
        ru.put("forge.mc.version.invalid", "Некорректная версия Minecraft для профиля Forge.");
        ru.put("forge.profile.invalid", "Кэшированный профиль Forge %s повреждён.");
        ru.put("forge.profile.inspect", "Не удалось проверить кэшированный профиль Forge: %s");
        ru.put("forge.config.read", "Не удалось прочитать версию Forge из настроек сборки: %s");
        ru.put("forge.config.write", "Не удалось сохранить версию Forge в настройках сборки: %s");
        ru.put("loader.installer.game.mismatch", "Установщик %1$s предназначен для Minecraft %2$s, ожидалась версия %3$s.");
        ru.put("loader.installer.output.missing", "Установщик %1$s не создал профиль %2$s.");
        ru.put("loader.network.redirects.exceeded", "Превышено допустимое число перенаправлений.");
        ru.put("loader.network.host.required", "Для безопасной загрузки необходимо указать разрешённый хост.");
        ru.put("loader.network.https.downgrade", "Запрещено перенаправление с HTTPS на незащищённое соединение.");
        ru.put("loader.network.http.status", "Ошибка сетевого запроса: HTTP %d.");
        ru.put("loader.network.cancelled", "Загрузка прервана.");
        ru.put("loader.network.size.exceeded", "Загрузка превысила допустимый размер %d байт.");
        ru.put("loader.network.size.mismatch", "Размер загрузки не совпадает: ожидалось %d байт, получено %d.");
        ru.put("loader.network.hash.mismatch", "Проверка %s не пройдена: ожидалось %s, получено %s.");
        ru.put("loader.installer.start", "Запуск установщика %s");
        ru.put("loader.installer.failure", "Установщик %s завершился с ошибкой (код %d): %s");
        ru.put("loader.installer.timeout", "Установщик %s превысил лимит времени (%d мин.) и был остановлен.");
        ru.put("loader.installer.cancelled", "Установка %s отменена.");
        ru.put("loader.installer.no.details", "подробности отсутствуют");
        ru.put("loader.installer.checksum.invalid", "Не удалось получить корректную SHA-1-сумму установщика %s.");
        ru.put("loader.installer.vanilla.missing", "Не найдены файлы Minecraft %2$s для установки %1$s.");
        ru.put("loader.installer.profile.missing", "В установщике %s отсутствует install_profile.json.");
        ru.put("loader.installer.profile.invalid", "Установщик %s содержит некорректный install_profile.json.");
        ru.put("loader.installer.log.read.error", "Не удалось прочитать вывод установщика %s.");
        ru.put("loader.profile.invalid", "Профиль %2$s загрузчика %1$s некорректен.");
        ru.put("loader.libraries.missing", "После установки %s остались отсутствующие библиотеки.");
        ru.put("loader.url-less.no-path", "В профиле %s у библиотеки без URL не указан путь.");
        ru.put("loader.url-less.missing", "Установщик %1$s не создал библиотеку без URL: %2$s");
        ru.put("loader.url-less.bad-sha1", "Библиотека %2$s, созданная установщиком %1$s, не прошла проверку SHA-1.");
        ru.put("loader.url.rejected", "Загрузка разрешена только с официального HTTPS-хоста %s.");
        ru.put("neoforge.versions.invalid", "Сервер NeoForge вернул некорректный список версий.");
        ru.put("neoforge.versions.empty", "Сервер NeoForge вернул пустой список версий.");
        ru.put("neoforge.versions.failed", "Не удалось получить список версий NeoForge.");
        ru.put("neoforge.cache.write", "Не удалось сохранить список версий NeoForge: %s");
        ru.put("neoforge.cache.stale", "Используется сохранённый список NeoForge; обновление не удалось: %s");
        ru.put("neoforge.unsupported", "Для Minecraft %s не поддерживается эта версия NeoForge.");
        ru.put("neoforge.version.none", "Не найдена версия NeoForge для Minecraft %s.");
        ru.put("neoforge.version.mismatch", "Версия NeoForge %s не подходит для Minecraft %s.");
        ru.put("neoforge.profile.inspect", "Не удалось проверить кэшированный профиль NeoForge: %s");
        ru.put("neoforge.version.invalid", "Некорректная версия NeoForge.");
        ru.put("neoforge.config.read", "Не удалось прочитать версию NeoForge из настроек сборки: %s");
        ru.put("neoforge.config.write", "Не удалось сохранить версию NeoForge в настройках сборки: %s");
        ru.put("label.not.found", "Ничего не найдено для ");
        ru.put("label.downloading", "Загрузка...");
        ru.put("label.installed", "Установлено!");
        ru.put("label.error", "Ошибка");
        ru.put("error", "Ошибка");
        ru.put("label.logs", "Логирование процесса установки");
        ru.put("label.initializing", "Инициализация...");
        ru.put("label.completed", "Завершено");
        ru.put("label.error.status", "Ошибка");
        ru.put("error.name.empty", "Имя не может быть пустым");
        ru.put("error.build.exists", "Сборка уже существует!");
        ru.put("error.connection", "Ошибка подключения. Пожалуйста, проверьте интернет.");
        ru.put("button.search", "Найти");
        ru.put("button.install", "Установить");
        ru.put("button.save", "Сохранить");
        ru.put("button.save.changes", "СОХРАНИТЬ ИЗМЕНЕНИЯ");
        ru.put("button.clear", "Очистить");
        ru.put("button.copy", "Копировать");
        
        // InstallWindow
        ru.put("window.install", "[game] Менеджер установок");
        ru.put("button.choose.icon", "[folder] Выбрать иконку");
        ru.put("label.build.icon", "[image] Иконка сборки:");
        ru.put("label.build.name", "Название сборки:");
        ru.put("label.nickname", "Никнейм:");
        ru.put("label.ram", "ОЗУ (ГБ):");
        ru.put("label.java.version", "Версия Java:");
        ru.put("button.install", "[play] УСТАНОВИТЬ");
        
        // InstanceView
        ru.put("button.play", "ИГРАТЬ");
        ru.put("button.stop", "Остановить");
        ru.put("button.folder", "[folder] Папка");
        ru.put("label.ram.example", "Например: 4");
        
        // InstanceView stats labels
        ru.put("stat.version", "ВЕРСИЯ");
        ru.put("stat.type", "ДВИЖОК");
        ru.put("stat.memory", "ПАМЯТЬ");
        ru.put("stat.launches", "ЗАПУСКИ");
        ru.put("stat.playtime", "ЧАСОВ ИГРЫ");
        ru.put("label.screenshots", "Скриншоты");
        
        // InstanceView action buttons
        ru.put("button.change.icon", "[image] Сменить иконку");
        ru.put("button.change.settings", "[wrench] Изменить ОЗУ/Java");
        ru.put("button.change.nickname", "[edit] Изменить никнейм");
        ru.put("button.export.build", "[export] Экспорт сборки");
        ru.put("button.delete.build", "[delete] Удалить сборку");
        ru.put("button.mods", "[mods] Моды");
        ru.put("button.open.folder", "[folder] Папка игры");
        
        // ModUI
        ru.put("label.no.mods", "Нет установленных модов");
        ru.put("label.supported.formats", "Поддерживаемы форматы");
        ru.put("label.mod.version", "Версия");
        ru.put("label.mod.loader", "Модлоадер");
        ru.put("label.mod.for", "Для");
        ru.put("label.mod.downloads", "Загрузок");
        
        // InstallWindow
        ru.put("label.select.version", "Выберите версию игры");
        
        // DownloadTask
        ru.put("label.preparation", "Подготовка...");
        ru.put("label.downloading.file", "Загрузка файла");
        ru.put("install.progress.files", "Файлы: %d / %d");
        ru.put("install.progress.preparing", "Подготовка загрузки");
        ru.put("install.progress.eta", "осталось ~%s");
        ru.put("install.progress.title", "Установка: %s");
        ru.put("install.progress.unit.b", "Б");
        ru.put("install.progress.unit.kb", "КБ");
        ru.put("install.progress.unit.mb", "МБ");
        ru.put("install.progress.unit.gb", "ГБ");
        ru.put("install.progress.unit.bps", "Б/с");
        ru.put("install.progress.unit.kbps", "КБ/с");
        ru.put("install.progress.unit.mbps", "МБ/с");
        ru.put("mods.back", "Назад");
        ru.put("mods.heading", "Моды · %s · %s · %s");
        ru.put("mods.title", "Моды");
        ru.put("mods.subtitle", "%s · Minecraft %s · %s");
        ru.put("mods.check.dependencies", "Проверить зависимости");
        ru.put("mods.fabric.required", "Для модов нужен Fabric");
        ru.put("mods.fabric.install", "Открыть установку Fabric");
        ru.put("mods.error.version", "Не удалось прочитать версию игры из instance.json.");
        ru.put("mods.installed", "Установленные");
        ru.put("mods.installed.yes", "Установлен ✓");
        ru.put("mods.catalog", "Каталог Modrinth");
        ru.put("mods.search.installed", "Поиск установленных модов");
        ru.put("mods.search.catalog", "Название или ID мода Modrinth");
        ru.put("mods.search.or.link", "Мод, ID Modrinth или ссылка на .jar");
        ru.put("mods.search", "Найти");
        ru.put("mods.retry", "Повторить");
        ru.put("link.copied", "Ссылка скопирована");
        ru.put("mods.catalog.error", "Не удалось загрузить каталог.");
        ru.put("mods.loading.more", "Загружаем ещё…");
        ru.put("mods.no.compatible.results", "Нет модов для %s. Снять фильтр совместимости?");
        ru.put("mods.remove.compatibility.filter", "Снять фильтр совместимости");
        ru.put("mods.sort.relevance", "Релевантность");
        ru.put("mods.sort.downloads", "Скачивания");
        ru.put("mods.sort.followers", "Подписчики");
        ru.put("mods.sort.updated", "Обновлённые");
        ru.put("mods.sort.newest", "Новые");
        ru.put("mods.category.all", "Все");
        ru.put("mods.category.adventure", "Приключения");
        ru.put("mods.category.decoration", "Декор");
        ru.put("mods.category.utility", "Утилиты");
        ru.put("mods.category.optimization", "Оптимизация");
        ru.put("mods.category.technology", "Технологии");
        ru.put("mods.category.library", "Библиотеки");
        String[][] modrinthCategoriesRu = {
            {"fabric", "Fabric"}, {"neoforge", "NeoForge"}, {"babric", "Babric"}, {"forge", "Forge"},
            {"quilt", "Quilt"}, {"bukkit", "Bukkit"}, {"datapack", "Датапаки"}, {"equipment", "Снаряжение"},
            {"cursed", "Проклятые"}, {"mobs", "Существа"}, {"food", "Еда"}, {"liteloader", "LiteLoader"},
            {"folia", "Folia"}, {"minigame", "Мини-игры"}, {"transportation", "Транспорт"}, {"social", "Социальные"},
            {"magic", "Магия"}, {"storage", "Хранилища"}, {"worldgen", "Генерация мира"}, {"game-mechanics", "Игровые механики"},
            {"economy", "Экономика"}, {"management", "Управление"}, {"lightweight", "Лёгкие"}, {"multiplayer", "Мультиплеер"},
            {"paper", "Paper"}, {"purpur", "Purpur"}, {"spigot", "Spigot"}, {"sponge", "Sponge"},
            {"velocity", "Velocity"}, {"waterfall", "Waterfall"}, {"bungeecord", "BungeeCord"}, {"vanilla", "Vanilla"},
            {"canvas", "Canvas"}, {"iris", "Iris"}, {"optifine", "OptiFine"}, {"minecraft", "Minecraft"},
            {"modloader", "Модлоадеры"}, {"rift", "Rift"}, {"geyser", "Geyser"}, {"fabric/forge", "Fabric / Forge"},
            {"client", "Клиент"}, {"server", "Сервер"}, {"resourcepack", "Наборы ресурсов"}, {"shader", "Шейдеры"},
            {"ornithe", "Ornithe"}, {"legacy-fabric", "Legacy Fabric"}, {"bta-babric", "BTA Babric"}, {"nilloader", "Nilloader"},
            {"decoration", "Декор"}, {"adventure", "Приключения"},
            {"utility", "Утилиты"}, {"optimization", "Оптимизация"}, {"technology", "Технологии"}, {"library", "Библиотеки"}
        };
        for (String[] category : modrinthCategoriesRu) ru.put("mods.category." + category[0], category[1]);
        ru.put("mods.categories", "Категории");
        ru.put("mods.categories.count", "Категории · %d");
        ru.put("mods.categories.reset", "Сбросить категории");
        ru.put("mods.back.to.catalog", "К каталогу");
        ru.put("mods.details.tab.overview", "Обзор");
        ru.put("mods.details.tab.versions", "Версии");
        ru.put("mods.details.tab.gallery", "Галерея");
        ru.put("mods.details.tab.links", "Ссылки и информация");
        ru.put("mods.gallery.title", "Галерея");
        ru.put("mods.gallery.none", "Изображений галереи нет.");
        ru.put("mods.versions.title", "Версии");
        ru.put("mods.versions.none", "Совместимых версий для этой сборки нет.");
        ru.put("mods.source.modrinth", "Modrinth");
        ru.put("mods.source.local", "Локальный файл");
        ru.put("mods.project.page", "Страница");
        ru.put("mods.link.website", "Сайт");
        ru.put("mods.image.badge", "Изображение / значок");
        ru.put("mods.delete.card", "Удалить мод");
        ru.put("mods.delete.card.confirm", "Удалить «%s»? От него зависят моды: %d. Их работа может нарушиться.");
        ru.put("mods.link.prompt.catalog", "Вставьте ссылку Modrinth или .jar");
        ru.put("mods.compatibility.unknown", "Нет совместимой версии для этой сборки");
        ru.put("mods.compatibility.on.install", "Совместимость проверится при установке");
        ru.put("mods.compatible", "Совместимо");
        ru.put("mods.direct.jar", "Прямая JAR-ссылка");
        ru.put("mods.version.after.download", "версия после загрузки");
        ru.put("mods.will.also.install", "Будет также установлено");
        ru.put("mods.dependencies.none", "Дополнительные зависимости не требуются");
        ru.put("mods.description.title", "Описание");
        ru.put("mods.links.title", "Ссылки");
        ru.put("mods.link.sources", "Исходники");
        ru.put("mods.license", "Лицензия");
        ru.put("mods.support", "Клиент / сервер");
        ru.put("mods.details.error", "Не удалось загрузить детали мода. Попробуйте открыть карточку снова.");
        ru.put("mods.sort.name", "По имени");
        ru.put("mods.sort.date", "По дате");
        ru.put("mods.sort", "Сортировка");
        ru.put("mods.open.folder", "Открыть папку");
        ru.put("mods.add.file", "Добавить файл");
        ru.put("mods.check.updates", "Проверить обновления");
        ru.put("mods.remove.selected", "Удалить выбранные");
        ru.put("mods.only.compatible", "Только совместимые с моей версией");
        ru.put("mods.loading", "Загрузка…");
        ru.put("mods.no.results", "Ничего не найдено");
        ru.put("mods.search.error", "Ошибка запроса");
        ru.put("mods.project.stats", "%s загрузок · %s подписчиков · %s");
        ru.put("mods.install", "Установить");
        ru.put("mods.versions.available", "версий доступно");
        ru.put("mods.confirm.install", "Будут установлены:");
        ru.put("mods.dependency", "зависимость");
        ru.put("mods.optional", "Дополнительно");
        ru.put("mods.incompatible.warning", "Несовместимые зависимости (не будут установлены):");
        ru.put("mods.total.size", "Общий размер: %s");
        ru.put("mods.cancel", "Отмена");
        ru.put("mods.resolving", "Проверка зависимостей…");
        ru.put("mods.resolve.error", "Не удалось разрешить зависимости");
        ru.put("mods.downloading", "Загрузка: %s");
        ru.put("mods.installing", "Установка модов");
        ru.put("mods.disable", "Выключить");
        ru.put("mods.enable", "Включить");
        ru.put("mods.update", "Обновить");
        ru.put("mods.counter", "%d модов, %d отключено, %d с обновлениями");
        ru.put("mods.select.first", "Сначала выберите моды.");
        ru.put("mods.remove.confirm", "Удалить выбранные моды?");
        ru.put("mods.orphaned.dependencies", "У %d автоматических зависимостей больше нет требующих модов. Удалить их?");
        ru.put("mods.remove.dependencies", "Удалить зависимости");
        ru.put("mods.update.available", "Доступно обновление: %s");
        ru.put("mods.scanning.dependencies", "Проверка fabric.mod.json зависимостей…");
        ru.put("mods.dependencies.ok", "Отсутствующие зависимости не найдены.");
        ru.put("mods.dependencies.not.found", "Некоторые отсутствующие зависимости не удалось сопоставить с Modrinth.");
        ru.put("mods.jar.too.large", "Размер JAR превышает ограничение 200 МБ.");
        ru.put("mods.jar.invalid", "Файл не является корректным Fabric-модом (нет fabric.mod.json).");
        ru.put("mods.jar.confirm", "Добавить мод %s версии %s?");
        ru.put("mods.curseforge.unsupported", "Пока поддерживается только Modrinth и прямые .jar");
        ru.put("mods.link.invalid", "Неверная ссылка. Используйте Modrinth или HTTPS-ссылку на .jar.");
        ru.put("mods.link.prompt", "Вставьте ссылку или ID");
        ru.put("mods.add.link", "Добавить");
        ru.put("mods.paste", "Вставить");
        ru.put("mods.drag.jar", "Перетащите .jar сюда, чтобы добавить мод.");
        ru.put("mods.launch.incompatible", "Fabric обнаружил несовместимые моды или отсутствующие зависимости. Проверить и установить недостающее?");
        ru.put("mods.install.missing", "Установить недостающее");
        
        // JavaRuntimeManager
        ru.put("error.java.install.failed", "Не удалось установить Java");
        ru.put("progress.java.download", "Загрузка Java");
        ru.put("error.java.download.failed", "Не удалось загрузить Java");
        ru.put("error.java.version.detect.failed", "Не удалось определить версию Java");
        
        // Minecraft installation progress
        ru.put("progress.analyzing.game", "Анализ файлов игры...");
        ru.put("progress.java.runtime", "Загрузка Java Runtime");
        ru.put("progress.extracting.java", "Распаковка Java...");
        
        // MinecraftInstaller
        ru.put("error.download.versions", "Не удалось загрузить версии");
        ru.put("error.version.not.found", "Версия не найдена в манифесте Mojang!");
        ru.put("progress.downloading.libs", "Загрузка библиотек");
        ru.put("progress.waiting.libs", "Библиотеки");
        ru.put("progress.syncing.assets", "Синхронизация ассетов");
        ru.put("progress.waiting.assets", "Ассеты");
        
        // Sidebar
        ru.put("sidebar.home", "Главная (Зажать: Настройки)");
        ru.put("sidebar.add.version", "Добавить новую версию");
        
        // InstallWindow errors
        ru.put("error.fill.all.fields", "Заполните все поля (Имя, Ник, ОЗУ)");
        ru.put("error.select.version", "Выберите версию игры");
        ru.put("error.build.already.exists", "Сборка уже существует!");
        ru.put("error.connection", "Ошибка подключения");
        
        // IconSelector
        ru.put("window.choose.icon", "Выбор иконки сборки");
        ru.put("dialog.select.image", "Выберите изображение");
        ru.put("filter.images", "Картинки");
        
        // InstanceView
        ru.put("window.rename.nick", "Изменить никнейм");
        ru.put("window.settings", "Настройки: ");
        ru.put("notification.export.success", "Сборка успешно экспортирована");
        ru.put("notification.export.content", "Файл сохранён");
        ru.put("button.export.open.folder", "Открыть папку");
        ru.put("notification.export.includes", "Файл включает:");
        ru.put("notification.export.config", "• Конфигурацию сборки");
        ru.put("notification.export.saves", "• Все сохранения игры");
        ru.put("notification.export.mods", "• Все установленные моды");
        ru.put("notification.export.mods.config", "• Конфигурацию модов");
        ru.put("notification.export.options", "• Настройки игры (options.txt)");
        ru.put("notification.export.share", "Можно поделиться этим файлом с друзьями.");
        ru.put("notification.export.import", "Они смогут импортировать сборку со всеми сохранениями!");
        ru.put("error.export", "Ошибка при экспорте сборки");
        
        // ModUI
        ru.put("window.install.mods", "Установка модов");
        
        // ModWindow
        ru.put("window.manage.mods", "Управление модами: ");
        
        // LogWindow
        ru.put("window.logs", "Консоль логов: ");
        ru.put("window.download.logs", "Статус загрузки и логирование");
        
        // ModWindow
        ru.put("notification.success", "Успех");
        ru.put("dialog.select.mod", "Выбрать мод");
        ru.put("notification.delete", "Удаление");
        ru.put("error.select.mod.download", "Выберите мод для скачивания");
        ru.put("error.select.mod.open", "Выберите мод");
        ru.put("error.select.mod.delete", "Выберите мод для удаления");
        
        // LogWindow
        ru.put("button.copy.logs", "[clipboard] Копировать логи");
        ru.put("button.clear.logs", "[delete] Очистить логи");
        ru.put("label.logs.hint", "[info] Здесь отображаются все логи запуска и работы игры.");
        ru.put("label.logs.copied", "Логи скопированы в буфер обмена");
        
        // IconSelector
        ru.put("button.add.icon", "[add] Добавить свою иконку");
        ru.put("window.icon.select", "Выбор иконки сборки");
        
        // DownloadStatusBar
        ru.put("label.stage.initializing", "Инициализация...");
        ru.put("label.stage.completed", "Завершено");
        ru.put("label.stage.error", "Ошибка");
        ru.put("label.critical.error", "Критическая ошибка:");
        
        // NewsPanel
        ru.put("news.test", "Beta TEST");

        // InstanceView
        ru.put("button.settings", "Настройки");
        ru.put("menu.edit_icon", "Сменить иконку");
        ru.put("menu.edit_params", "Изменить ОЗУ / Java");
        ru.put("menu.change_nickname", "Изменить никнейм");
        ru.put("menu.export_zip", "Экспорт сборки");
        ru.put("menu.delete_instance", "Удалить сборку");
        ru.put("label.ready", "Готово к запуску");
        ru.put("label.hours_short", "ч.");

        ru.put("stat.version", "Версия");
        ru.put("stat.engine", "Движок");
        ru.put("stat.memory", "Память");
        ru.put("stat.java", "Java");
        ru.put("stat.launches", "Запуски");
        ru.put("stat.playtime", "Время игры");

        ru.put("button.play", "ИГРАТЬ");
        ru.put("button.folder", "ПАПКА ИГРЫ");
        ru.put("button.mods", "МОДЫ");
        ru.put("recent.title", "Последние сборки");
        ru.put("recent.empty", "Нет недавних сборок");
        ru.put("button.open", "Открыть лаунчер");
        ru.put("button.exit", "Закрыть лаунчер");
        ru.put("button.hide", "Скрыть лаунчер");
        ru.put("button.hide", "Скрыть лаунчер");
        ru.put("neoforge.modern.list.failed", "Не удалось загрузить современный список NeoForge: %s");
        ru.put("neoforge.legacy.list.failed", "Не удалось загрузить список NeoForge 1.20.1: %s");
        ru.put("neoforge.legacy.list.empty", "Список legacy NeoForge для 1.20.1 пуст.");
        ru.put("loader.config.read", "Не удалось прочитать версию загрузчика из настроек сборки: %s");
        ru.put("loader.config.write", "Не удалось сохранить версию загрузчика в настройках сборки: %s");
        ru.put("minecraft.installer.loader.start", "Установка профиля %1$s для Minecraft %2$s");
        ru.put("minecraft.installer.cancelled", "Установка загрузчика отменена.");
        ru.put("java.old.auto.selected", "Для старой версии автоматически используется Java");
        ru.put("java.old.runtime.missing", "Не удалось найти подходящую установку Java для старой версии Minecraft:");
        
        // Английские переводы
        Map<String, String> en = new HashMap<>();
        en.put("app.title", "DanKertCraft Launcher");
        en.put("home", "Home");
        en.put("settings", "Settings");
        en.put("about", "About");
        en.put("play", "Play");
        en.put("install", "Install");
        en.put("uninstall", "Uninstall");
        en.put("delete_all_data", "Delete All Data");
        en.put("export", "Export");
        en.put("import", "Import");
        en.put("theme", "Theme:");
        en.put("theme.dark", "Dark");
        en.put("theme.light", "Light");
        en.put("language", "Language:");
        en.put("language.ru", "Русский");
        en.put("language.en", "English");
        en.put("ram", "RAM (GB):");
        en.put("username", "Username:");
        en.put("export.path", "Export Folder:");
        en.put("autorun", "Run with Windows");
        en.put("create.shortcut", "Create Shortcut");
        en.put("delete.shortcut", "Delete Shortcut");
        en.put("check.autorun", "Check Autorun");
        en.put("delete.all.data", "Delete All Data");
        en.put("notification.changed", "Changed!");
        en.put("notification.exported", "[ok] Exported!");
        en.put("notification.imported", "[ok] Imported!");
        en.put("notification.language.changed", "[ok] Language changed...");
        en.put("notification.deleted", "[ok] Deleted!");
        en.put("notification.error", "[error] Error!");
        en.put("stats.launches", "LAUNCHES");
        en.put("stats.playtime", "HOURS PLAYED");
        en.put("menu.all.title", "ALL BUILDS");
        en.put("menu.all.builds", "ALL BUILDS MENU");
        en.put("game.name", "Name:");
        en.put("game.version", "Version:");
        en.put("game.size", "Size:");
        en.put("browser.title", "Select Folder");
        en.put("confirm.delete", "Are you sure? This will delete all data!");
        en.put("confirm.delete.title", "Delete confirmation");
        en.put("confirm.delete.message", "Are you sure you want to delete this build?");
        en.put("confirm.delete.irreversible", "This action cannot be undone!");
        en.put("error.setup", "Error during setup!");
        en.put("error.launch", "Error during launch!");
        en.put("close", "Close");
        en.put("cancel", "Cancel");
        en.put("ok", "OK");
        en.put("button.ok", "OK");
        en.put("yes", "Yes");
        en.put("no", "No");
        en.put("button.yes", "Yes");
        en.put("button.no", "No");
        en.put("save", "Save");
        en.put("apply", "Apply");
        en.put("settings.title", "Launcher Settings");
        en.put("settings.header", "Launcher and game settings");
        en.put("settings.assets", "Clean assets");
        en.put("settings.assets.desc", "Removes downloaded assets and textures (cache). This will not remove game saves.");
        en.put("settings.java", "Java Management");
        en.put("settings.java.desc", "Removes downloaded Java Runtime versions to free disk space.");
        en.put("settings.minecraft", "Minecraft Settings");
        en.put("settings.minecraft.desc", "Version, mod type and allocated memory");
        en.put("settings.hide", "Hide window on game launch");
        en.put("settings.hide.desc", "Automatically hides the launcher when the game starts");
        en.put("settings.autorun", "Autostart");
        en.put("settings.autorun.desc", "Enable launcher autostart when the system starts.");
        en.put("button.delete.cache", "Clear cache");
        en.put("notification.cache.cleared", "Cache cleared successfully");
        en.put("notification.instance.deleted", "Instance deleted");
        en.put("notification.instance.deleted.content", "Instance deleted successfully:");
        en.put("settings.logwindow", "Show log window");
        en.put("settings.logwindow.desc", "Open the log window after the game exits. Disabled by default.");
        en.put("settings.shortcut", "Create shortcuts");
        en.put("settings.shortcut.desc", "Create shortcuts on desktop and Start menu");
        en.put("button.delete.assets", "Delete assets");
        en.put("button.delete.java", "Delete Java Runtime");
        en.put("button.delete.minecraft", "Delete all builds");
        en.put("button.delete.data", "Delete all data");
        en.put("button.export", "Export");
        en.put("button.import", "Import");
        en.put("button.reload", "[refresh] Reload");
        en.put("recent.title", "Latest builds");
        en.put("recent.empty", "No recent instances");
        en.put("button.open", "Open Launcher");
        en.put("button.exit", "Close Launcher");
        en.put("button.hide", "Hide Launcher");
        en.put("button.hide", "Hide Launcher");
        en.put("notification.assets.deleted", "Assets deleted successfully");
        en.put("notification.java.deleted", "Java Runtime deleted successfully");
        en.put("notification.minecraft.deleted", "[ok] Builds deleted successfully");
        en.put("settings.cache", "Caching");
        en.put("settings.cache.desc", "Game version caching is always enabled for quick access");
        en.put("settings.delete", "Delete All Data");
        en.put("settings.delete.desc", "Completely remove all downloaded builds, versions and configuration data");
        en.put("settings.delete.confirm", "Are you sure?");
        en.put("settings.delete.confirm.desc", "This will delete ALL builds and versions data\nThis action is irreversible");
        en.put("settings.minecraft.delete", "Delete all builds");
        en.put("settings.export.all", "Export all builds");
        en.put("settings.export.path", "Select export folder");
        en.put("settings.export.path.desc", "Select folder to save exported builds");
        en.put("settings.language.title", "Language");
        en.put("settings.language.desc", "Select the application interface language.");
        en.put("button.select.path", "Select Folder");
        en.put("button.export.all", "Export");
        en.put("button.select", "Select");
        en.put("notification.success", "[ok] Success");
        en.put("notification.confirm", "Confirmation");
        en.put("notification.warning", "[warn] Warning!");
        en.put("confirm.proceed", "Proceed?");
        en.put("mod.title", "MODIFICATIONS");
        en.put("mod.search.title", "SEARCH MODS");
        en.put("mod.open.error", "Failed to open folder: ");
        en.put("mod.info", "Supported formats: .jar, .zip | Total mods: ");
        en.put("mod.downloads.text", " downloads");
        en.put("mod.more", " more");
        en.put("button.settings", "Settings");
        en.put("button.export", "Export");
        en.put("button.add.icon", "Add custom icon");
        en.put("button.select.icon", "Select icon");
        en.put("button.import", "Import");
        en.put("button.logs.copy", "Copy logs");
        en.put("button.crash.open", "Open crash-report");
        en.put("button.logs.clear", "Clear logs");
        en.put("button.cancel", "Cancel");
        en.put("label.status", "Game running...");
        en.put("label.nick.new", "Enter new player nickname:");
        en.put("label.icon", "Build icon:");
        en.put("label.name", "Build name:");
        en.put("label.nickname", "Nickname:");
        en.put("label.memory", "Allocated memory (GB):");
        en.put("label.java", "Java version:");
        en.put("label.launcher", "Installation Manager");
        en.put("label.launch.params", "LAUNCH PARAMETERS");
        en.put("label.install.params", "RAM (GB):");
        en.put("label.java.version", "Java version:");
        en.put("label.version.not.selected", "NOT SELECTED");
        en.put("label.loader.fabric", "Loader: Fabric");
        en.put("label.version.info", "Version not installed or selected!");
        en.put("label.version.desc", "First download and run a version in the main menu\nto create the necessary mod files.");
        en.put("label.searching", "Searching...");
        en.put("neoforge.versions.loading", "Loading NeoForge versions...");
        en.put("neoforge.versions.error", "Could not load NeoForge versions.");
        en.put("forge.versions.loading", "Loading Forge versions...");
        en.put("forge.versions.error", "Could not load Forge versions.");
        en.put("forge.versions.load.failed.log", "Could not load Forge versions: %s");
        en.put("neoforge.versions.load.failed.log", "Could not load NeoForge versions: %s");
        en.put("forge.metadata.empty", "The Forge version list is empty.");
        en.put("forge.coordinate.invalid", "Invalid Forge version coordinate.");
        en.put("profile.arguments.unresolved.removed", "Removed unresolved JVM placeholders: %s");
        en.put("profile.arguments.unresolved.one", "Unresolved JVM placeholder: %s");
        en.put("forge.metadata.failed", "Could not retrieve the Forge version list.");
        en.put("forge.promotions.failed", "Could not retrieve Forge promotions: %s");
        en.put("forge.cache.stale", "Using the cached Forge list; refresh failed: %s");
        en.put("forge.cache.write", "Could not save the Forge version list: %s");
        en.put("forge.unsupported", "Forge supports Minecraft %2$s and newer (selected %1$s).");
        en.put("forge.version.none", "No Forge version was found for Minecraft %s.");
        en.put("forge.version.mismatch", "Forge version %s does not match Minecraft %s.");
        en.put("forge.version.invalid", "Invalid Forge version.");
        en.put("forge.mc.version.invalid", "Invalid Minecraft version for a Forge profile.");
        en.put("forge.profile.invalid", "Cached Forge profile %s is invalid.");
        en.put("forge.profile.inspect", "Could not inspect cached Forge profile: %s");
        en.put("forge.config.read", "Could not read the Forge version from instance settings: %s");
        en.put("forge.config.write", "Could not save the Forge version to instance settings: %s");
        en.put("loader.installer.game.mismatch", "%1$s installer targets Minecraft %2$s; expected %3$s.");
        en.put("loader.installer.output.missing", "%1$s installer did not create profile %2$s.");
        en.put("loader.network.redirects.exceeded", "The maximum number of redirects was exceeded.");
        en.put("loader.network.host.required", "An allowed host is required for secure downloads.");
        en.put("loader.network.https.downgrade", "Redirects from HTTPS to an insecure connection are forbidden.");
        en.put("loader.network.http.status", "Network request failed: HTTP %d.");
        en.put("loader.network.cancelled", "Download was cancelled.");
        en.put("loader.network.size.exceeded", "Download exceeded the maximum size of %d bytes.");
        en.put("loader.network.size.mismatch", "Download size mismatch: expected %d bytes, received %d.");
        en.put("loader.network.hash.mismatch", "%s validation failed: expected %s, got %s.");
        en.put("loader.installer.start", "Starting %s installer");
        en.put("loader.installer.failure", "%s installer failed (code %d): %s");
        en.put("loader.installer.timeout", "%s installer exceeded the time limit (%d min) and was stopped.");
        en.put("loader.installer.cancelled", "%s installation was cancelled.");
        en.put("loader.installer.no.details", "no details available");
        en.put("loader.installer.checksum.invalid", "Could not retrieve a valid SHA-1 checksum for the %s installer.");
        en.put("loader.installer.vanilla.missing", "Minecraft %2$s files are missing for the %1$s installation.");
        en.put("loader.installer.profile.missing", "%s installer is missing install_profile.json.");
        en.put("loader.installer.profile.invalid", "%s installer contains an invalid install_profile.json.");
        en.put("loader.installer.log.read.error", "Could not read %s installer output.");
        en.put("loader.profile.invalid", "%s profile %s is invalid.");
        en.put("loader.libraries.missing", "Some libraries are still missing after %s installation.");
        en.put("loader.url-less.no-path", "%s profile has no path for a library without a URL.");
        en.put("loader.url-less.missing", "%s installer did not create URL-less library: %s");
        en.put("loader.url-less.bad-sha1", "%s installer-created library failed SHA-1 validation: %s");
        en.put("loader.url.rejected", "Downloads are allowed only from official HTTPS host %s.");
        en.put("neoforge.versions.invalid", "NeoForge returned an invalid version list.");
        en.put("neoforge.versions.empty", "NeoForge returned an empty version list.");
        en.put("neoforge.versions.failed", "Could not retrieve the NeoForge version list.");
        en.put("neoforge.cache.write", "Could not save the NeoForge version list: %s");
        en.put("neoforge.cache.stale", "Using the cached NeoForge list; refresh failed: %s");
        en.put("neoforge.unsupported", "This NeoForge version does not support Minecraft %s.");
        en.put("neoforge.version.none", "No NeoForge version was found for Minecraft %s.");
        en.put("neoforge.version.mismatch", "NeoForge version %s does not match Minecraft %s.");
        en.put("neoforge.profile.inspect", "Could not inspect cached NeoForge profile: %s");
        en.put("neoforge.version.invalid", "Invalid NeoForge version.");
        en.put("neoforge.config.read", "Could not read the NeoForge version from instance settings: %s");
        en.put("neoforge.config.write", "Could not save the NeoForge version to instance settings: %s");
        en.put("label.not.found", "Nothing found for ");
        en.put("label.downloading", "Downloading...");
        en.put("label.installed", "Installed!");
        en.put("label.error", "Error");
        en.put("error", "Error");
        en.put("label.logs", "Installation logging");
        en.put("label.initializing", "Initializing...");
        en.put("label.completed", "Completed");
        en.put("label.error.status", "Error");
        en.put("error.name.empty", "Name cannot be empty");
        en.put("error.build.exists", "Build already exists!");
        en.put("error.connection", "Connection error. Please check your internet.");
        en.put("button.search", "Search");
        en.put("button.install", "Install");
        en.put("button.save", "Save");
        en.put("button.save.changes", "SAVE CHANGES");
        en.put("button.clear", "Clear");
        en.put("button.copy", "Copy");
        
        // InstanceView
        en.put("button.play", "PLAY");
        en.put("button.stop", "STOP");
        en.put("button.folder", "Folder");
        en.put("label.ram.example", "For example: 4");
        
        // InstanceView stats labels
        en.put("stat.version", "VERSION");
        en.put("stat.type", "ENGINE");
        en.put("stat.memory", "MEMORY");
        en.put("stat.launches", "LAUNCHES");
        en.put("stat.playtime", "PLAYTIME HOURS");
        en.put("label.screenshots", "Screenshots");
        
        // InstanceView action buttons
        en.put("button.change.icon", "Change icon");
        en.put("button.change.settings", "Change RAM/Java");
        en.put("button.change.nickname", "Change nickname");
        en.put("button.export.build", "Export build");
        en.put("button.delete.build", "Delete build");
        en.put("button.mods", "Mods");
        en.put("button.open.folder", "Game folder");
        
        // DownloadTask
        en.put("label.preparation", "Preparation...");
        en.put("label.downloading.file", "Downloading file");
        en.put("install.progress.files", "Files: %d / %d");
        en.put("install.progress.preparing", "Preparing download");
        en.put("install.progress.eta", "left ~%s");
        en.put("install.progress.title", "Installing: %s");
        en.put("install.progress.unit.b", "B");
        en.put("install.progress.unit.kb", "KB");
        en.put("install.progress.unit.mb", "MB");
        en.put("install.progress.unit.gb", "GB");
        en.put("install.progress.unit.bps", "B/s");
        en.put("install.progress.unit.kbps", "KB/s");
        en.put("install.progress.unit.mbps", "MB/s");
        en.put("mods.back", "Back");
        en.put("mods.heading", "Mods · %s · %s · %s");
        en.put("mods.title", "Mods");
        en.put("mods.subtitle", "%s · Minecraft %s · %s");
        en.put("mods.check.dependencies", "Check dependencies");
        en.put("mods.fabric.required", "Mods require Fabric");
        en.put("mods.fabric.install", "Open Fabric installation");
        en.put("mods.error.version", "Could not read the game version from instance.json.");
        en.put("mods.installed", "Installed");
        en.put("mods.installed.yes", "Installed ✓");
        en.put("mods.catalog", "Modrinth catalog");
        en.put("mods.search.installed", "Search installed mods");
        en.put("mods.search.catalog", "Modrinth mod name or ID");
        en.put("mods.search.or.link", "Mod name, Modrinth ID, or .jar link");
        en.put("mods.search", "Search");
        en.put("mods.retry", "Retry");
        en.put("link.copied", "Link copied");
        en.put("mods.catalog.error", "Could not load catalog.");
        en.put("mods.loading.more", "Loading more…");
        en.put("mods.no.compatible.results", "No mods for %s. Remove compatibility filter?");
        en.put("mods.remove.compatibility.filter", "Remove compatibility filter");
        en.put("mods.sort.relevance", "Relevance");
        en.put("mods.sort.downloads", "Downloads");
        en.put("mods.sort.followers", "Followers");
        en.put("mods.sort.updated", "Updated");
        en.put("mods.sort.newest", "Newest");
        en.put("mods.category.all", "All");
        en.put("mods.category.adventure", "Adventure");
        en.put("mods.category.decoration", "Decoration");
        en.put("mods.category.utility", "Utility");
        en.put("mods.category.optimization", "Optimization");
        en.put("mods.category.technology", "Technology");
        en.put("mods.category.library", "Libraries");
        String[][] modrinthCategoriesEn = {
            {"fabric", "Fabric"}, {"neoforge", "NeoForge"}, {"babric", "Babric"}, {"forge", "Forge"},
            {"quilt", "Quilt"}, {"bukkit", "Bukkit"}, {"datapack", "Data packs"}, {"equipment", "Equipment"},
            {"cursed", "Cursed"}, {"mobs", "Mobs"}, {"food", "Food"}, {"liteloader", "LiteLoader"},
            {"folia", "Folia"}, {"minigame", "Minigames"}, {"transportation", "Transportation"}, {"social", "Social"},
            {"magic", "Magic"}, {"storage", "Storage"}, {"worldgen", "World generation"}, {"game-mechanics", "Game mechanics"},
            {"economy", "Economy"}, {"management", "Management"}, {"lightweight", "Lightweight"}, {"multiplayer", "Multiplayer"},
            {"paper", "Paper"}, {"purpur", "Purpur"}, {"spigot", "Spigot"}, {"sponge", "Sponge"},
            {"velocity", "Velocity"}, {"waterfall", "Waterfall"}, {"bungeecord", "BungeeCord"}, {"vanilla", "Vanilla"},
            {"canvas", "Canvas"}, {"iris", "Iris"}, {"optifine", "OptiFine"}, {"minecraft", "Minecraft"},
            {"modloader", "Mod loaders"}, {"rift", "Rift"}, {"geyser", "Geyser"}, {"fabric/forge", "Fabric / Forge"},
            {"client", "Client"}, {"server", "Server"}, {"resourcepack", "Resource packs"}, {"shader", "Shaders"},
            {"ornithe", "Ornithe"}, {"legacy-fabric", "Legacy Fabric"}, {"bta-babric", "BTA Babric"}, {"nilloader", "Nilloader"},
            {"decoration", "Decoration"}, {"adventure", "Adventure"},
            {"utility", "Utility"}, {"optimization", "Optimization"}, {"technology", "Technology"}, {"library", "Libraries"}
        };
        for (String[] category : modrinthCategoriesEn) en.put("mods.category." + category[0], category[1]);
        en.put("mods.categories", "Categories");
        en.put("mods.categories.count", "Categories · %d");
        en.put("mods.categories.reset", "Reset categories");
        en.put("mods.back.to.catalog", "Back to catalog");
        en.put("mods.details.tab.overview", "Overview");
        en.put("mods.details.tab.versions", "Versions");
        en.put("mods.details.tab.gallery", "Gallery");
        en.put("mods.details.tab.links", "Links & info");
        en.put("mods.gallery.title", "Gallery");
        en.put("mods.gallery.none", "No gallery images.");
        en.put("mods.versions.title", "Versions");
        en.put("mods.versions.none", "No compatible versions for this instance.");
        en.put("mods.source.modrinth", "Modrinth");
        en.put("mods.source.local", "Local file");
        en.put("mods.project.page", "Page");
        en.put("mods.link.website", "Website");
        en.put("mods.image.badge", "Image / badge");
        en.put("mods.delete.card", "Delete mod");
        en.put("mods.delete.card.confirm", "Delete “%s”? Mods depending on it: %d. Their functionality may be affected.");
        en.put("mods.link.prompt.catalog", "Paste a Modrinth or .jar link");
        en.put("mods.compatibility.unknown", "No compatible version for this instance");
        en.put("mods.compatibility.on.install", "Compatibility is checked during install");
        en.put("mods.compatible", "Compatible");
        en.put("mods.direct.jar", "Direct JAR link");
        en.put("mods.version.after.download", "version after download");
        en.put("mods.will.also.install", "Will also be installed");
        en.put("mods.dependencies.none", "No additional dependencies required");
        en.put("mods.description.title", "Description");
        en.put("mods.links.title", "Links");
        en.put("mods.link.sources", "Source");
        en.put("mods.license", "License");
        en.put("mods.support", "Client / server");
        en.put("mods.details.error", "Could not load mod details. Try opening the card again.");
        en.put("mods.sort.name", "By name");
        en.put("mods.sort.date", "By date");
        en.put("mods.sort", "Sort");
        en.put("mods.open.folder", "Open folder");
        en.put("mods.add.file", "Add file");
        en.put("mods.check.updates", "Check updates");
        en.put("mods.remove.selected", "Remove selected");
        en.put("mods.only.compatible", "Only compatible with my version");
        en.put("mods.loading", "Loading…");
        en.put("mods.no.results", "No results found");
        en.put("mods.search.error", "Request failed");
        en.put("mods.project.stats", "%s downloads · %s followers · %s");
        en.put("mods.install", "Install");
        en.put("mods.versions.available", "versions available");
        en.put("mods.confirm.install", "Will be installed:");
        en.put("mods.dependency", "dependency");
        en.put("mods.optional", "Optional");
        en.put("mods.incompatible.warning", "Incompatible dependencies (will not be installed):");
        en.put("mods.total.size", "Total size: %s");
        en.put("mods.cancel", "Cancel");
        en.put("mods.resolving", "Resolving dependencies…");
        en.put("mods.resolve.error", "Could not resolve dependencies");
        en.put("mods.downloading", "Downloading: %s");
        en.put("mods.installing", "Installing mods");
        en.put("mods.disable", "Disable");
        en.put("mods.enable", "Enable");
        en.put("mods.update", "Update");
        en.put("mods.counter", "%d mods, %d disabled, %d with updates");
        en.put("mods.select.first", "Select mods first.");
        en.put("mods.remove.confirm", "Remove selected mods?");
        en.put("mods.orphaned.dependencies", "%d automatic dependencies are no longer required. Remove them?");
        en.put("mods.remove.dependencies", "Remove dependencies");
        en.put("mods.update.available", "Update available: %s");
        en.put("mods.scanning.dependencies", "Checking fabric.mod.json dependencies…");
        en.put("mods.dependencies.ok", "No missing dependencies found.");
        en.put("mods.dependencies.not.found", "Some missing dependencies could not be matched on Modrinth.");
        en.put("mods.jar.too.large", "JAR exceeds the 200 MB size limit.");
        en.put("mods.jar.invalid", "Not a valid Fabric mod (fabric.mod.json is missing).");
        en.put("mods.jar.confirm", "Add mod %s version %s?");
        en.put("mods.curseforge.unsupported", "Only Modrinth and direct .jar links are supported for now.");
        en.put("mods.link.invalid", "Invalid link. Use Modrinth or an HTTPS .jar URL.");
        en.put("mods.link.prompt", "Paste a link or ID");
        en.put("mods.add.link", "Add");
        en.put("mods.paste", "Paste");
        en.put("mods.drag.jar", "Drop a .jar here to add a mod.");
        en.put("mods.launch.incompatible", "Fabric reported incompatible mods or missing dependencies. Check and install missing dependencies?");
        en.put("mods.install.missing", "Install missing dependencies");
        
        // JavaRuntimeManager
        en.put("error.java.install.failed", "Failed to install Java");
        en.put("progress.java.download", "Downloading Java");
        en.put("error.java.download.failed", "Failed to download Java");
        en.put("error.java.version.detect.failed", "Failed to detect Java version");
        
        // Minecraft installation progress
        en.put("progress.analyzing.game", "Analyzing game files...");
        en.put("progress.java.runtime", "Downloading Java Runtime");
        en.put("progress.extracting.java", "Extracting Java...");
        
        // MinecraftInstaller
        en.put("error.download.versions", "Failed to download versions");
        en.put("error.version.not.found", "Version not found in Mojang manifest!");
        en.put("progress.downloading.libs", "Downloading libraries");
        en.put("progress.waiting.libs", "Libraries");
        en.put("progress.syncing.assets", "Syncing assets");
        en.put("progress.waiting.assets", "Assets");
        
        en.put("neoforge.modern.list.failed", "Could not load the modern NeoForge version list: %s");
        en.put("neoforge.legacy.list.failed", "Could not load the NeoForge 1.20.1 version list: %s");
        en.put("neoforge.legacy.list.empty", "The NeoForge 1.20.1 legacy version list is empty.");
        en.put("loader.config.read", "Could not read the loader version from instance settings: %s");
        en.put("loader.config.write", "Could not save the loader version to instance settings: %s");
        en.put("minecraft.installer.loader.start", "Installing the %1$s profile for Minecraft %2$s");
        en.put("minecraft.installer.cancelled", "Loader installation was cancelled.");
        en.put("java.old.auto.selected", "Java is automatically selected for this older version:");
        en.put("java.old.runtime.missing", "Could not find a suitable Java runtime for this older Minecraft version:");
        en.put("button.clear.logs", "[delete] Clear logs");
        en.put("button.copy.logs", "[clipboard] Copy logs");
        en.put("button.export.open.folder", "Open folder");
        en.put("dialog.select.image", "Select an image");
        en.put("error.export", "Failed to export the instance");
        en.put("error.fill.all.fields", "Fill in all fields (Name, Nickname, RAM)");
        en.put("error.select.version", "Select a Minecraft version");
        en.put("filter.images", "Images");
        en.put("label.build.name", "Instance name:");
        en.put("label.critical.error", "Critical error:");
        en.put("label.logs.hint", "[info] Launch and application logs are shown here.");
        en.put("label.ram", "RAM (GB):");
        en.put("label.ready", "Ready to play");
        en.put("label.stage.completed", "Completed");
        en.put("label.stage.error", "Error");
        en.put("label.stage.initializing", "Initializing...");
        en.put("news.test", "Beta TEST");
        en.put("notification.export.content", "File saved");
        en.put("notification.export.success", "Instance exported successfully");
        en.put("sidebar.add.version", "Add a new version");
        en.put("sidebar.home", "Home (hold for Settings)");
        en.put("window.choose.icon", "Choose an instance icon");
        en.put("window.download.logs", "Download status and logs");
        en.put("window.logs", "Log console: ");
        en.put("window.rename.nick", "Change nickname");
        en.put("window.settings", "Settings: ");
        
        translations.put(ConfigManager.LANGUAGE_RUSSIAN, ru);
        translations.put(ConfigManager.LANGUAGE_ENGLISH, en);
    }
    
    /**
     * Получить переведённую строку.
     * @param key ключ переводимой строки
     * @param language язык ('ru' или 'en')
     * @return переведённая строка или ключ, если перевод не найден
     */
    public static String get(String key, String language) {
        if (!ConfigManager.isSupportedLanguage(language)) {
            language = ConfigManager.LANGUAGE_ENGLISH;
        }

        Map<String, String> lang = translations.getOrDefault(language,
                translations.get(ConfigManager.LANGUAGE_ENGLISH));
        String translated = lang.get(key);
        if (translated != null) return translated;
        translated = translations.get(ConfigManager.LANGUAGE_ENGLISH).get(key);
        if (translated != null) return translated;
        if (missingKeysLogged.add(key)) LogService.warn("[LanguageStrings] Отсутствует ключ перевода: " + key);
        return key;
    }

    /** Returns translation keys missing from the requested language. */
    public static Set<String> getMissingKeys(Collection<String> keys, String language) {
        if (!ConfigManager.isSupportedLanguage(language)) {
            language = ConfigManager.LANGUAGE_ENGLISH;
        }
        Map<String, String> lang = translations.get(language);
        if (lang == null) return new TreeSet<>(keys);
        Set<String> missing = new TreeSet<>();
        for (String key : keys) if (!lang.containsKey(key)) missing.add(key);
        return missing;
    }
    
    /**
     * Получить переведённую строку на основе языка из ConfigManager.
     * @param key ключ переводимой строки
     * @return переведённая строка
     */
    public static String get(String key) {
        String language = currentLanguageProperty.get();
        return get(key, language);
    }
    
    // ====== РЕАКТИВНАЯ СИСТЕМА ОБНОВЛЕНИЯ ЯЗЫКА ======
    
    /**
     * Изменить язык интерфейса и уведомить все слушатели.
     * Все UI элементы с привязанными StringProperty автоматически обновятся.
     * 
     * @param language код языка ('ru' или 'en')
     */
    public static void setLanguage(String language) {
        if (!ConfigManager.isSupportedLanguage(language)) {
            language = ConfigManager.LANGUAGE_ENGLISH;
        }
        ConfigManager.getInstance().setLanguage(language);
        currentLanguageProperty.set(language);
        LogService.info("[LanguageStrings] Язык изменён на: " + language);
    }
    
    /**
     * Получить текст без префиксов иконок.
     * Удаляет текстовые префиксы вроде "[ok]" и возвращает только текст.
     * @param key ключ переводимой строки
     * @return текст без префиксов иконок
     */
    public static String getText(String key) {
        String text = get(key);
        if (text != null && text.startsWith("[") && text.contains("]")) {
            int endBracket = text.indexOf("]");
            return text.substring(endBracket + 1).trim();
        }
        return text;
    }
    
    /**
     * Получить текст без префиксов иконок для конкретного языка.
     */
    public static String getText(String key, String language) {
        String text = get(key, language);
        if (text != null && text.startsWith("[") && text.contains("]")) {
            int endBracket = text.indexOf("]");
            return text.substring(endBracket + 1).trim();
        }
        return text;
    }
    
    /**
     * Получить StringProperty для привязки к UI компонентам.
     * Текст будет автоматически обновляться при смене языка.
     * 
     * Пример использования:
     * playButton.textProperty().bind(LanguageStrings.getStringProperty("play"));
     * 
     * @param key ключ переводимой строки
     * @return StringProperty с автоматическим обновлением
     */
    public static StringProperty getStringProperty(String key) {
        StringProperty property = new SimpleStringProperty(getText(key));
        
        // Добавляем слушателя: когда язык меняется, обновляем свойство
        currentLanguageProperty.addListener((obs, oldVal, newVal) -> {
            property.set(getText(key, newVal));
        });
        
        return property;
    }
    
    /**
     * Получить текущий язык интерфейса.
     */
    public static String getCurrentLanguage() {
        return currentLanguageProperty.get();
    }
    
    /**
     * Получить StringProperty текущего языка (для наблюдения за изменениями).
     */
    public static StringProperty getCurrentLanguageProperty() {
        return currentLanguageProperty;
    }
    
    /**

     * Получить StringProperty для текстового элемента.
     * Это простой способ привязать текст компонента к системе перевода.
     * 
     * Пример использования:
     * button.textProperty().bind(LanguageStrings.textProperty("play"));
     * 
     * @param key ключ переводимой строки
     * @return StringProperty с текущим переводом
     */
    public static StringProperty textProperty(String key) {
        return getStringProperty(key);
    }
}
