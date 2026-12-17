package ru.urfu.service.fsm.checkin;

import ru.urfu.application.BotResponse;
import ru.urfu.model.Sphere;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.SessionStore;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

/**
 * Состояние ожидания заметки к отметке настроения.
 * Принимает текст заметки или {@code /skip} и переводит на шаг предпросмотра,
 * по {@code /back} возвращает к выбору сферы.
 */
public class NoteState implements DialogState {

    /**
     * Приглашение ввести заметку или пропустить шаг.
     */
    static final String PROMPT = "Добавьте заметку или отправьте /skip";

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
     * Сфера, выбранная на предыдущем шаге.
     */
    private final Sphere sphere;

    /**
     * Создаёт состояние ввода заметки.
     *
     * @param sessionStore    хранилище состояний диалогов
     * @param moodRepository  репозиторий записей настроения
     * @param clock           источник времени; время приводится к московскому (UTC+3)
     * @param keyboardFactory фабрика клавиатур для шагов чекина
     * @param score           оценка настроения
     * @param sphere          выбранная сфера
     * @throws NullPointerException если любой из объектных аргументов равен {@code null}
     */
    public NoteState(
            SessionStore sessionStore,
            MoodRepository moodRepository,
            Clock clock,
            CheckinKeyboardFactory keyboardFactory,
            int score,
            Sphere sphere
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        this.moodRepository = Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        this.clock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
        this.keyboardFactory = Objects.requireNonNull(keyboardFactory, "keyboardFactory не может быть null");
        this.score = score;
        this.sphere = Objects.requireNonNull(sphere, "sphere не может быть null");
    }

    /**
     * Возвращает сохранённую оценку настроения.
     *
     * @return оценка настроения
     */
    int getScore() {
        return score;
    }

    /**
     * Возвращает выбранную сферу.
     *
     * @return выбранная сфера
     */
    Sphere getSphere() {
        return sphere;
    }

    @Override
    public BotResponse handle(UUID userId, String input) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(input, "input не может быть null");

        String trimmed = input.trim();
        if (CheckinEntryState.CMD_BACK.equalsIgnoreCase(trimmed)) {
            DialogState prevState = new SphereState(
                    sessionStore, moodRepository, clock, keyboardFactory, score
            );
            sessionStore.save(userId, prevState);
            return new BotResponse(SphereState.PROMPT, keyboardFactory.createSphereKeyboard());
        }
        if (CheckinEntryState.CMD_SKIP.equalsIgnoreCase(trimmed)) {
            return transitionToPreview(userId, "");
        }
        if (trimmed.startsWith("/")) {
            return new BotResponse(CheckinEntryState.UNKNOWN_COMMAND, keyboardFactory.createNoteKeyboard());
        }
        return transitionToPreview(userId, trimmed);
    }

    /**
     * Сохраняет состояние предпросмотра с указанной заметкой и возвращает карточку.
     *
     * @param userId идентификатор пользователя
     * @param note   текст заметки (пустая строка при пропуске)
     * @return карточка предпросмотра с клавиатурой
     */
    private BotResponse transitionToPreview(UUID userId, String note) {
        PreviewState previewState = new PreviewState(
                sessionStore, moodRepository, clock, keyboardFactory, score, sphere, note
        );
        sessionStore.save(userId, previewState);
        return new BotResponse(previewState.buildPreview(), keyboardFactory.createPreviewKeyboard());
    }
}
