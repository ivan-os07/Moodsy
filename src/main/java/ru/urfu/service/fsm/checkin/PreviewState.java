package ru.urfu.service.fsm.checkin;

import ru.urfu.application.BotResponse;
import ru.urfu.model.MoodEntry;
import ru.urfu.model.Sphere;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.SessionStore;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

/**
 * Состояние предпросмотра и подтверждения отметки настроения.
 * По {@code /approve} сохраняет запись и завершает диалог, по {@code /reject}
 * завершает диалог без сохранения, по {@code /back} возвращает к вводу заметки.
 */
public class PreviewState implements DialogState {

    /**
     * Команда подтверждения и сохранения записи.
     */
    private static final String CMD_APPROVE = "/approve";

    /**
     * Команда отмены записи.
     */
    private static final String CMD_REJECT = "/reject";

    /**
     * Максимально допустимая оценка для отображения в карточке.
     */
    private static final int MAX_SCORE = 10;

    /**
     * Подсказка о доступных действиях на шаге предпросмотра.
     */
    private static final String PREVIEW_HINT =
            "Пожалуйста, подтвердите запись с помощью /approve или отмените через /reject.";

    /**
     * Сообщение об успешном сохранении записи.
     */
    private static final String SAVED = "✅ Запись сохранена.";

    /**
     * Сообщение о завершении диалога без сохранения.
     */
    private static final String EXITED = "Сессия завершена без сохранения отметки";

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
     * Оценка настроения.
     */
    private final int score;

    /**
     * Выбранная сфера.
     */
    private final Sphere sphere;

    /**
     * Текст заметки (пустая строка при отсутствии).
     */
    private final String note;

    /**
     * Создаёт состояние предпросмотра отметки настроения.
     *
     * @param sessionStore    хранилище состояний диалогов
     * @param moodRepository  репозиторий записей настроения
     * @param clock           источник времени; время приводится к московскому (UTC+3)
     * @param keyboardFactory фабрика клавиатур для шагов чекина
     * @param score           оценка настроения
     * @param sphere          выбранная сфера
     * @param note            текст заметки
     * @throws NullPointerException если любой из обязательных аргументов равен {@code null}
     */
    public PreviewState(
            SessionStore sessionStore,
            MoodRepository moodRepository,
            Clock clock,
            CheckinKeyboardFactory keyboardFactory,
            int score,
            Sphere sphere,
            String note
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        this.moodRepository = Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        this.clock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
        this.keyboardFactory = Objects.requireNonNull(keyboardFactory, "keyboardFactory не может быть null");
        this.score = score;
        this.sphere = Objects.requireNonNull(sphere, "sphere не может быть null");
        this.note = note == null ? "" : note;
    }

    /**
     * Возвращает оценку настроения.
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

    /**
     * Возвращает текст заметки.
     *
     * @return текст заметки
     */
    String getNote() {
        return note;
    }

    /**
     * Строит текст карточки предпросмотра.
     *
     * @return карточка с оценкой, сферой, заметкой и командами подтверждения
     */
    String buildPreview() {
        return """
                📋 Предпросмотр карточки:
                • Оценка: %s/%s
                • Сфера: %s
                • Заметка:%s
                Подтвердите запись:
                /approve — сохранить
                /reject — отменить
                """.formatted(
                score,
                MAX_SCORE,
                sphere.getDisplayName(),
                note.isEmpty() ? "" : " " + note
        );
    }

    @Override
    public BotResponse handle(UUID userId, String input) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(input, "input не может быть null");

        String trimmed = input.trim();
        if (CheckinEntryState.CMD_BACK.equalsIgnoreCase(trimmed)) {
            DialogState prevState = new NoteState(
                    sessionStore, moodRepository, clock, keyboardFactory, score, sphere
            );
            sessionStore.save(userId, prevState);
            return new BotResponse(NoteState.PROMPT, keyboardFactory.createNoteKeyboard());
        }
        if (CheckinEntryState.CMD_SKIP.equalsIgnoreCase(trimmed)) {
            return new BotResponse(
                    CheckinEntryState.SKIP_ERROR + '\n' + PREVIEW_HINT,
                    keyboardFactory.createPreviewKeyboard()
            );
        }
        if (CMD_APPROVE.equalsIgnoreCase(trimmed)) {
            MoodEntry entry = new MoodEntry(LocalDateTime.now(clock), score, sphere, note);
            moodRepository.save(userId, entry);
            sessionStore.remove(userId);
            return new BotResponse(SAVED);
        }
        if (CMD_REJECT.equalsIgnoreCase(trimmed)) {
            sessionStore.remove(userId);
            return new BotResponse(EXITED);
        }
        return new BotResponse(PREVIEW_HINT, keyboardFactory.createPreviewKeyboard());
    }
}
