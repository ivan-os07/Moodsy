package ru.urfu.service.fsm.checkin;

import ru.urfu.application.BotResponse;
import ru.urfu.model.Sphere;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.SessionStore;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Состояние ожидания выбора сферы настроения.
 * Хранит выбранную оценку, при корректной сфере переводит на шаг ввода заметки,
 * по {@code /back} возвращает к выбору оценки.
 */
public class SphereState implements DialogState {

    /**
     * Сообщение с предложением выбрать сферу.
     */
    static final String PROMPT = """
            Выберете сферу из предложенных:
            Дела, Общение, Здоровье, Отдых
            """;

    /**
     * Сообщение об ошибке при выборе неизвестной сферы.
     */
    private static final String SPHERE_ERROR = "❌Ошибка: НЕОБХОДИМО выбрать только из предложенных сфер.";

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
     * Оценка настроения, выбранная на предыдущем шаге.
     */
    private final int score;

    /**
     * Создаёт состояние выбора сферы настроения.
     *
     * @param sessionStore    хранилище состояний диалогов
     * @param moodRepository  репозиторий записей настроения
     * @param clock           источник времени; время приводится к московскому (UTC+3)
     * @param keyboardFactory фабрика клавиатур для шагов чекина
     * @param score           оценка настроения с предыдущего шага
     * @throws NullPointerException если любой из объектных аргументов равен {@code null}
     */
    public SphereState(
            SessionStore sessionStore,
            MoodRepository moodRepository,
            Clock clock,
            CheckinKeyboardFactory keyboardFactory,
            int score
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        this.moodRepository = Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        this.clock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
        this.keyboardFactory = Objects.requireNonNull(keyboardFactory, "keyboardFactory не может быть null");
        this.score = score;
    }

    /**
     * Возвращает сохранённую оценку настроения.
     *
     * @return оценка настроения
     */
    int getScore() {
        return score;
    }

    @Override
    public BotResponse handle(UUID userId, String input) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(input, "input не может быть null");

        String trimmed = input.trim();
        if (CheckinEntryState.CMD_BACK.equalsIgnoreCase(trimmed)) {
            DialogState prevState = new ScoreState(
                    sessionStore, moodRepository, clock, keyboardFactory
            );
            sessionStore.save(userId, prevState);
            return new BotResponse(ScoreState.PROMPT, keyboardFactory.createScoreKeyboard());
        }
        if (CheckinEntryState.CMD_SKIP.equalsIgnoreCase(trimmed)) {
            return new BotResponse(CheckinEntryState.SKIP_ERROR, keyboardFactory.createSphereKeyboard());
        }
        if (trimmed.startsWith("/")) {
            return new BotResponse(CheckinEntryState.UNKNOWN_COMMAND, keyboardFactory.createSphereKeyboard());
        }

        Optional<Sphere> resolved = resolveSphere(trimmed);
        if (resolved.isEmpty()) {
            return new BotResponse(SPHERE_ERROR, keyboardFactory.createSphereKeyboard());
        }

        DialogState nextState = new NoteState(
                sessionStore, moodRepository, clock, keyboardFactory, score, resolved.get()
        );
        sessionStore.save(userId, nextState);
        return new BotResponse(NoteState.PROMPT, keyboardFactory.createNoteKeyboard());
    }

    /**
     * Ищет сферу по отображаемому названию без учёта регистра.
     *
     * @param input введённое название сферы
     * @return найденная сфера или пустой {@link Optional}, если сфера не найдена
     */
    private Optional<Sphere> resolveSphere(String input) {
        for (Sphere sphere : Sphere.values()) {
            if (sphere.getDisplayName().equalsIgnoreCase(input)) {
                return Optional.of(sphere);
            }
        }
        return Optional.empty();
    }
}
