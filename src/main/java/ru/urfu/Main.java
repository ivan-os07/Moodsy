package ru.urfu;

import ru.urfu.config.TelegramConfig;
import ru.urfu.repository.sqlite.Database;
import ru.urfu.config.DatabaseConfig;
import ru.urfu.repository.sqlite.RepositoryException;
import ru.urfu.repository.sqlite.SqliteAccountMerger;
import ru.urfu.repository.sqlite.SqliteMoodRepository;
import ru.urfu.repository.sqlite.SqliteUserRepository;
import ru.urfu.transport.discord.DiscordBot;
import ru.urfu.config.DiscordConfig;
import ru.urfu.transport.telegram.TelegramBot;

import java.time.Clock;
import java.time.ZoneOffset;


/**
 * Точка входа в приложение.
 */
public class Main {
    /**
     * Точка входа в приложение.
     * Запускает инициализацию и конфигурацию компонентов Telegram-бота.
     *
     * @param args аргументы командной строки, передаваемые при запуске приложения
     */
    public static void main(String[] args) {
        // Загрузка конфигурационных данных
        TelegramConfig tgConfig;
        try {
            tgConfig = new TelegramConfig();
        } catch (IllegalStateException e) {
            System.err.println(e.getMessage());
            e.printStackTrace();
            return;
        }
        DiscordConfig dcConfig;
        try {
            dcConfig = new DiscordConfig();
        } catch (IllegalStateException e) {
            System.err.println(e.getMessage());
            e.printStackTrace();
            return;
        }
        Database database;
        try {
            database = new Database(new DatabaseConfig().getPath());
        } catch (RepositoryException e) {
            System.err.println("Не удалось открыть базу данных" + e.getMessage());
            e.printStackTrace();
            return;
        }

        DiscordBot discordBot = null;

        try (database) {
            // время мск UTC+3
            BotComposition composition = new BotComposition(
                    Clock.system(ZoneOffset.ofHours(3)),
                    new SqliteMoodRepository(database),
                    new SqliteUserRepository(database),
                    new SqliteAccountMerger(database)
            );
            try {
                if (dcConfig.getBotToken().isPresent()) {
                    try {
                        discordBot = new DiscordBot(composition.getDispatcher(),
                                composition.getUserService());
                        discordBot.start(dcConfig.getBotToken().get());
                    } catch (Exception e) {
                        System.err.println("Не удалось запустить discord бота");
                        e.printStackTrace();
                        discordBot = null;
                    }
                }

                // Инициализация и запуск транспортного слоя (Telegram-бота)
                // Использование try-with-resources гарантирует корректное закрытие ресурсов бота
                try (TelegramBot telegramBot = new TelegramBot(
                        tgConfig.getBotToken(),
                        composition.getDispatcher(),
                        composition.getUserService()
                )) {
                    telegramBot.start();
                }
            } finally {
                if (discordBot != null) {
                    discordBot.stop();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
