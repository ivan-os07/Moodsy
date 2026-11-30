package ru.urfu.transport.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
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
import ru.urfu.application.BotResponse;
import ru.urfu.commands.CommandDispatcher;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.service.UserService;

import java.util.*;

/**
 * Класс реализующий Discord бота.
 *
 */
public class DiscordBot extends ListenerAdapter {
    private static final String ARGS_OPTION = "args";

    private final CommandDispatcher commandDispatcher;
    private final UserService userService;

    private final DiscordMessageText messageText = new DiscordMessageText();
    private final DiscordKeyboardFactory keyboardFactory = new
            DiscordKeyboardFactory();
    /**
     * Подключение к дс
     */
    private JDA jda;

    public DiscordBot(
            CommandDispatcher commandDispatcher,
            UserService userService) {
        this.commandDispatcher = Objects.requireNonNull(
                commandDispatcher, "commandDispatcher не может быть null"
        );
        this.userService = Objects.requireNonNull(userService, "userService не может быть null");


    }

    public void start(String token) throws InterruptedException {
        jda = JDABuilder.createLight(token, List.of(GatewayIntent.DIRECT_MESSAGES,
                        GatewayIntent.MESSAGE_CONTENT))
                .addEventListeners(this).build();
        jda.awaitReady();
        jda.updateCommands().addCommands(createSlashCommands()).queue();
        System.out.println("Discord-бот запущен и слушает...");
    }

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
                        messageText.MAX_LENGHT
                );

                List<ActionRow> rows = response.keyboard()
                        .map(keyboardFactory::createRows)
                        .orElse(List.of());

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

                List<ActionRow> rows = response.keyboard()
                        .map(keyboardFactory::createRows)
                        .orElse(List.of());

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
                    messageText.MAX_LENGHT);
            List<ActionRow> rows =
                    response.keyboard().map(keyboardFactory::createRows).orElse(List.of());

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

    private String toSlashName(String commandKey) {
        String name = commandKey.startsWith("/") ? commandKey.substring(1) : commandKey;
        return name.toLowerCase(Locale.ROOT);
    }


    private BotResponse handle(String discordUserId, String text) {
        PlatformIdentity identity = new PlatformIdentity(PlatformType.DISCORD, discordUserId);
        UUID userId = userService.getOrCreateUserId(identity);
        return commandDispatcher.handle(userId, text);

    }

    private void sendRemainingParts(InteractionHook hook, List<String> parts, List<ActionRow> rows) {
        for (int i = 1; i < parts.size(); i++) {
            WebhookMessageCreateAction message = hook.sendMessage(parts.get(i));
            if (i == parts.size() - 1 && !rows.isEmpty()) {
                message.setComponents(rows);
            }
            message.queue();
        }
    }
}
