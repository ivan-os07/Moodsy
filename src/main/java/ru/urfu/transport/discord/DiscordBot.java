package ru.urfu.transport.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageCreateAction;
import ru.urfu.MoodsyBot;
import ru.urfu.application.BotResponse;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;

import java.util.*;

/**
 * Класс реализующий Discord бота.
 *
 */
public class DiscordBot extends ListenerAdapter {
    /**
     * Название необязательного параметра слеш-команд с аргументами,
     * например {@code /history 5}
     */
    private static final String ARGS_OPTION = "args";
    /**
     * Точка входа ядра бота для обработки запросов.
     */
    private final MoodsyBot bot;
    /**
     * Разбивает и обрезает текст ответа под ограничения Discord.
     */
    private final DiscordMessageText messageText = new DiscordMessageText();
    /**
     * Сборка кнопок
     */
    private final DiscordKeyboardFactory keyboardFactory = new
            DiscordKeyboardFactory();
    /**
     * Подключение к дс
     */
    private JDA jda;

    /**
     * Создаёт Discord-бота с переданным ядром обработки запросов.
     *
     * @param bot точка входа ядра бота
     * @throws NullPointerException если {@code bot} равен {@code null}
     */
    public DiscordBot(MoodsyBot bot) {
        this.bot = Objects.requireNonNull(bot, "bot не может быть null");
    }

    /**
     * Подключается к Discord, регистрируем слеш-команды
     * и начинает принимать сообщения (события)
     * Метод не блокирует поток так как JDA
     * работает в других потоках, нежели TelegramBot
     * @param token токен discordBot
     * @throws InterruptedException если ожидаемое подключение прервано
     */
    public void start(String token) throws InterruptedException {
        jda = JDABuilder.createLight(token, List.of(GatewayIntent.DIRECT_MESSAGES,
                        GatewayIntent.MESSAGE_CONTENT))
                .addEventListeners(this).build();
        jda.awaitReady();
        jda.updateCommands().addCommands(createSlashCommands()).queue();
        System.out.println("Discord-бот запущен и слушает...");
    }

    /**
     * Отключается от дискорда, если нет подключения ничего не делает
     */
    public void stop() {
        if (jda != null) {
            jda.shutdown();
        }
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        event.deferReply().queue(hook -> {
            try {
                String text = "/" + event.getName();
                OptionMapping args = event.getOption(ARGS_OPTION);

                if (args != null && !args.getAsString().isBlank()) {
                    text += " " + args.getAsString().trim();
                }

                BotResponse response = handle(event.getUser().getId(), text);

                List<String> parts = messageText.split(
                        response.text(),
                        DiscordMessageText.MAX_LENGTH
                );

                List<ActionRow> rows = createKeyboardRows(response);

                hook.editOriginal(parts.get(0))
                        .setComponents(parts.size() == 1 ? rows : List.of())
                        .queue();

                sendRemainingParts(hook, parts, rows);

            } catch (Exception e) {
                e.printStackTrace();
                hook.editOriginal("Что-то пошло не так, попробуйте еще раз")
                        .setComponents(List.of())
                        .queue();
            }
        }, error -> {
            error.printStackTrace();
        });
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        event.deferEdit().queue(hook -> {
            try {
                BotResponse response = handle(
                        event.getUser().getId(),
                        event.getComponentId()
                );

                List<ActionRow> rows = createKeyboardRows(response);

                hook.editOriginal(messageText.truncate(response.text()))
                        .setComponents(rows)
                        .queue();

            } catch (Exception e) {
                e.printStackTrace();

                hook.sendMessage("Что-то пошло не так, попробуйте еще раз")
                        .setEphemeral(true)
                        .queue();
            }
        }, error -> {
            error.printStackTrace();
        });
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot() || !event.isFromType(ChannelType.PRIVATE)) {
            return;
        }
        String text = event.getMessage().getContentRaw();
        if (text.isBlank()) {
            return;
        }
        try {
            BotResponse response = handle(event.getAuthor().getId(),
                    text);
            List<String> parts = messageText.split(response.text(),
                    DiscordMessageText.MAX_LENGTH);
            List<ActionRow> rows = createKeyboardRows(response);

            for (int i = 0; i < parts.size(); i++) {
                MessageCreateAction message = event.getChannel().sendMessage(parts.get(i));
                if (i == parts.size() - 1 && !rows.isEmpty()) {
                    message.setComponents(rows);
                }
                message.queue();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Создаёт слеш-команды.
     *
     * @return список описаний слеш-команд для регистрации в Discord
     */
    private List<SlashCommandData> createSlashCommands() {
        return List.of(
                createSlashCommand("start", "Начать работу с ботом"),
                createSlashCommand("help", "Показать список команд"),
                createSlashCommand("checkin", "Записать настроение"),
                createSlashCommand("stats", "Посмотреть статистику"),
                createSlashCommand("history", "Посмотреть историю настроения"),
                createSlashCommand("link", "Привязать аккаунт"),
                createSlashCommand("verify", "Подтвердить привязку аккаунта")
        );
    }

    /**
     * Создаёт описание одной слеш-команды для личных сообщений
     * с необязательным параметром аргументов.
     *
     * @param name        имя команды
     * @param description описание команды
     * @return описание слеш-команды
     */
    private SlashCommandData createSlashCommand(String name, String description) {
        return Commands.slash(name, description)
                .setContexts(InteractionContextType.BOT_DM)
                .addOption(
                        OptionType.STRING,
                        ARGS_OPTION,
                        "Аргументы команды",
                        false
                );
    }


    /**
     * Находит или создает внутреннего пользователя по
     * Discord-аккаунту и передает текст диспетчеру
     * @param discordUserId идентификатор пользователя в дискорде
     * @param text текст команды, сообщения или нажатой кнопки
     * @return ответ бота
     */
    private BotResponse handle(String discordUserId, String text) {
        PlatformIdentity identity = new PlatformIdentity(PlatformType.DISCORD, discordUserId);
        return bot.handle(identity, text);
    }

    /**
     * Отсылает остальные части длинного сообщения, кнопки прикрепляются к последней части.
     *
     * @param hook  контекст отложенного ответа на взаимодействие
     * @param parts части разбитого сообщения
     * @param rows  строки кнопок клавиатуры
     */
    private void sendRemainingParts(InteractionHook hook, List<String> parts, List<ActionRow> rows) {
        for (int i = 1; i < parts.size(); i++) {
            WebhookMessageCreateAction<Message> message = hook.sendMessage(parts.get(i));
            if (i == parts.size() - 1 && !rows.isEmpty()) {
                message.setComponents(rows);
            }
            message.queue();
        }
    }

    /**
     * Преобразует клавиатуру ответа в строки кнопок Discord.
     *
     * @param response ответ ядра бота
     * @return список строк кнопок или пустой список, если клавиатура не задана
     */
    private List<ActionRow> createKeyboardRows(BotResponse response) {
        return response.keyboard() != null
                ? keyboardFactory.createRows(response.keyboard())
                : List.of();
    }
}
