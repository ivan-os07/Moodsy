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
 * Состояние ожидания оценки настроения (от 1 до 10).
 * При корректной оценке переводит диалог на шаг выбора сферы,
 * при ошибке остаётся в этом же состоянии.
 */
public class ScoreState implements DialogState {

    /**
     * Приглашение ввести оценку.
     */
    static final String PROMPT = "Введите оценку от 1 до 10";

    /**
     * Минимально допустимая оценка настроения.
     */
    private static final int MIN_SCORE = 1;

    /**
     * Максимально допустимая оценка настроения.
     */
    private static final int MAX_SCORE = 10;

    /**
     * Сообщение об ошибке при вводе некорректной оценки.
     */
    private static final String SCORE_ERROR = "❌ Ошибка: оценка настроения должна быть числом от 1 до 10.";

    /**
     * Сообщение о невозможности вернуться назад с первого шага.
     */
    private static final String FIRST_STEP = "❌ Вы на первом шаге, вернуться назад нельзя.";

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
     * Создаёт состояние ожидания оценки настроения.
     *
     * @param sessionStore    хранилище состояний диалогов
     * @param moodRepository  репозиторий записей настроения
     * @param clock           источник времени; время приводится к московскому (UTC+3)
     * @param keyboardFactory фабрика клавиатур для шагов чекина
     * @throws NullPointerException если любой из аргументов равен {@code null}
     */
    public ScoreState(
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

        String trimmed = input.trim();
        if (CheckinEntryState.CMD_BACK.equalsIgnoreCase(trimmed)) {
            return new BotResponse(FIRST_STEP, keyboardFactory.createScoreKeyboard());
        }
        if (CheckinEntryState.CMD_SKIP.equalsIgnoreCase(trimmed)) {
            return new BotResponse(CheckinEntryState.SKIP_ERROR, keyboardFactory.createScoreKeyboard());
        }

        int score;
        try {
            score = Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return new BotResponse(SCORE_ERROR, keyboardFactory.createScoreKeyboard());
        }

        if (score < MIN_SCORE || score > MAX_SCORE) {
            return new BotResponse(SCORE_ERROR, keyboardFactory.createScoreKeyboard());
        }

        DialogState nextState = new SphereState(
                sessionStore, moodRepository, clock, keyboardFactory, score
        );
        sessionStore.save(userId, nextState);
        return new BotResponse(SphereState.PROMPT, keyboardFactory.createSphereKeyboard());
    }
}
