package ru.urfu.service.fsm.checkin;

import ru.urfu.application.BotResponse;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.SessionStore;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

/**
 * Входное состояние сценария {@code /checkin}.
 * Переводит пользователя на шаг ввода оценки и запрашивает оценку от 1 до 10.
 */
public class CheckinEntryState implements DialogState {

    /**
     * Команда возврата на предыдущий шаг.
     */
    static final String CMD_BACK = "/back";

    /**
     * Команда пропуска ввода заметки.
     */
    static final String CMD_SKIP = "/skip";

    /**
     * Сообщение об ошибке при вызове команды /skip не на шаге заметки.
     */
    static final String SKIP_ERROR = "❌ Ошибка: команда /skip доступна только при вводе заметки.";

    /**
     * Сообщение о неизвестной команде внутри шага чекина.
     */
    static final String UNKNOWN_COMMAND = "❌ Неизвестная команда. Доступны: /skip, /back, /exit";

    /**
     * Хранилище состояний диалогов.
     */
    private final SessionStore sessionStore;

    /**
     * Репозиторий записей настроения.
     */
    private final MoodRepository moodRepository;

    /**
     * Источник времени, приведённый к московскому (UTC+3).
     */
    private final Clock clock;

    /**
     * Фабрика клавиатур для шагов чекина.
     */
    private final CheckinKeyboardFactory keyboardFactory;

    /**
     * Создаёт входное состояние сценария чекина.
     *
     * @param sessionStore    хранилище состояний диалогов
     * @param moodRepository  репозиторий записей настроения
     * @param clock           источник времени; время приводится к московскому (UTC+3)
     * @param keyboardFactory фабрика клавиатур для шагов чекина
     * @throws NullPointerException если любой из аргументов равен {@code null}
     */
    public CheckinEntryState(
            SessionStore sessionStore,
            MoodRepository moodRepository,
            Clock clock,
            CheckinKeyboardFactory keyboardFactory
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        this.moodRepository = Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        this.clock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
        this.keyboardFactory = Objects.requireNonNull(keyboardFactory, "keyboardFactory не может быть null");
    }

    @Override
    public BotResponse handle(UUID userId, String input) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(input, "input не может быть null");

        DialogState nextState = new ScoreState(sessionStore, moodRepository, clock, keyboardFactory);
        sessionStore.save(userId, nextState);
        return new BotResponse(ScoreState.PROMPT, keyboardFactory.createScoreKeyboard());
    }
}
