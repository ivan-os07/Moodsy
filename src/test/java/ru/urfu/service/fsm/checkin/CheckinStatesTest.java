package ru.urfu.service.fsm.checkin;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import ru.urfu.application.BotResponse;
import ru.urfu.model.MoodEntry;
import ru.urfu.model.Sphere;
import ru.urfu.repository.inmemory.InMemoryMoodRepository;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.InMemorySessionStore;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Тестирование состояний пошагового диалога чекина ({@link DialogState}).
 */
class CheckinStatesTest {

    /**
     * Хранилище состояний диалогов.
     */
    private InMemorySessionStore sessionStore;

    /**
     * Репозиторий записей настроения в памяти.
     */
    private InMemoryMoodRepository moodRepository;

    /**
     * Источник фиксированного времени для тестов.
     */
    private Clock clock;

    /**
     * Фабрика клавиатур чекина.
     */
    private CheckinKeyboardFactory keyboardFactory;

    /**
     * Входное состояние сценария чекина.
     */
    private CheckinEntryState entryState;

    /**
     * Идентификатор тестового пользователя.
     */
    private UUID userId;

    /**
     * Инициализирует хранилища, время и входное состояние чекина.
     */
    @BeforeEach
    void setUp() {
        sessionStore = new InMemorySessionStore();
        moodRepository = new InMemoryMoodRepository();
        clock = Clock.fixed(Instant.parse("2026-11-02T12:00:00Z"), ZoneOffset.UTC);
        keyboardFactory = new CheckinKeyboardFactory();
        entryState = new CheckinEntryState(sessionStore, moodRepository, clock, keyboardFactory);
        userId = UUID.randomUUID();
    }

    /**
     * Проверяет, что входное состояние переводит пользователя в {@link ScoreState}
     * и возвращает приглашение с клавиатурой.
     */
    @Test
    void testStartCreatesScoreStateAndAsksForScore() {
        BotResponse response = startDialog();

        Assertions.assertEquals("Введите оценку от 1 до 10", response.text());
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertInstanceOf(ScoreState.class, currentState());
    }

    /**
     * Проверяет переход из {@link ScoreState} в {@link SphereState} при корректной оценке.
     */
    @Test
    void testHandleValidScoreSavesScoreAndAsksForSphere() {
        startDialog();

        BotResponse response = send("7");

        Assertions.assertEquals("""
                Выберете сферу из предложенных:
                Дела, Общение, Здоровье, Отдых
                """, response.text()
        );
        Assertions.assertNotNull(response.keyboard());

        SphereState state = Assertions.assertInstanceOf(SphereState.class, currentState());
        Assertions.assertEquals(7, state.getScore());
    }

    /**
     * Проверяет, что нечисловая строка не меняет {@link ScoreState}.
     */
    @Test
    void testHandleInvalidScoreStringStaysOnScore() {
        startDialog();
        DialogState before = currentState();

        BotResponse response = send("abc");

        Assertions.assertEquals(
                "❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                response.text()
        );
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertSame(before, currentState());
    }

    /**
     * Проверяет, что числа вне диапазона 1–10 не меняют {@link ScoreState}.
     */
    @Test
    void testHandleInvalidScoreIntStaysOnScore() {
        startDialog();
        DialogState before = currentState();

        Assertions.assertEquals(
                "❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                send("11").text()
        );
        Assertions.assertEquals(
                "❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                send("-11").text()
        );
        Assertions.assertSame(before, currentState());
    }

    /**
     * Проверяет переход из {@link NoteState} в {@link PreviewState} с текстом заметки.
     */
    @Test
    void testHandleValidNote() {
        startDialog();
        send("7");
        send("Дела");

        BotResponse response = send("очень много тикетов");

        Assertions.assertEquals(preview(7, "Дела", "очень много тикетов"), response.text());
        Assertions.assertNotNull(response.keyboard());

        PreviewState state = Assertions.assertInstanceOf(PreviewState.class, currentState());
        Assertions.assertEquals(7, state.getScore());
        Assertions.assertEquals(Sphere.WORK, state.getSphere());
        Assertions.assertEquals("очень много тикетов", state.getNote());
    }

    /**
     * Проверяет переход из {@link NoteState} в {@link PreviewState} при пустой строке.
     */
    @Test
    void testHandleValidEmptyNote() {
        startDialog();
        send("7");
        send("Дела");

        BotResponse response = send("");

        Assertions.assertEquals(preview(7, "Дела", ""), response.text());

        PreviewState state = Assertions.assertInstanceOf(PreviewState.class, currentState());
        Assertions.assertEquals("", state.getNote());
    }

    /**
     * Проверяет пропуск заметки по команде {@code /skip} на шаге {@link NoteState}.
     */
    @Test
    void testHandleValidCmdSkip() {
        startDialog();
        send("7");
        send("Дела");

        BotResponse response = send("/skip");

        Assertions.assertEquals(preview(7, "Дела", ""), response.text());

        PreviewState state = Assertions.assertInstanceOf(PreviewState.class, currentState());
        Assertions.assertEquals("", state.getNote());
    }

    /**
     * Проверяет ошибку при вызове {@code /skip} в {@link ScoreState} и {@link SphereState}.
     */
    @Test
    void testHandleInvalidCmdSkipNotPreview() {
        String expected = "❌ Ошибка: команда /skip доступна только при вводе заметки.";

        startDialog();
        Assertions.assertEquals(expected, send("/skip").text());
        Assertions.assertInstanceOf(ScoreState.class, currentState());

        send("7");
        Assertions.assertEquals(expected, send("/skip").text());
        Assertions.assertInstanceOf(SphereState.class, currentState());
    }

    /**
     * Проверяет ошибку при вызове {@code /skip} на шаге {@link PreviewState}.
     */
    @Test
    void testHandleInvalidCmdSkipPreview() {
        startDialog();
        send("7");
        send("Дела");
        send("заметка");

        BotResponse response = send("/skip");

        Assertions.assertEquals(
                "❌ Ошибка: команда /skip доступна только при вводе заметки.\n"
                        + "Пожалуйста, подтвердите запись с помощью /approve или отмените через /reject.",
                response.text()
        );
        Assertions.assertInstanceOf(PreviewState.class, currentState());
    }

    /**
     * Проверяет сохранение записи по {@code /approve} и удаление состояния из хранилища.
     */
    @Test
    void testHandleValidSave() {
        startDialog();
        send("7");
        send("Дела");
        send("заметка");

        BotResponse response = send("/approve");

        Assertions.assertEquals("✅ Запись сохранена.", response.text());
        Assertions.assertNull(response.keyboard());
        Assertions.assertFalse(sessionStore.hasSession(userId));

        MoodEntry savedEntry = moodRepository.findLast(userId, 1).getFirst();
        Assertions.assertEquals(7, savedEntry.score());
        Assertions.assertEquals(Sphere.WORK, savedEntry.sphere());
        Assertions.assertEquals("заметка", savedEntry.note());
        Assertions.assertEquals(
                LocalDateTime.now(clock.withZone(ZoneOffset.ofHours(3))),
                savedEntry.createdAt()
        );
    }

    /**
     * Проверяет отмену записи по {@code /reject} без сохранения в репозиторий.
     */
    @Test
    void testHandleRejectCancelsSessionWithoutSaving() {
        startDialog();
        send("7");
        send("Дела");
        send("заметка");

        BotResponse response = send("/reject");

        Assertions.assertEquals("Сессия завершена без сохранения отметки", response.text());
        Assertions.assertFalse(sessionStore.hasSession(userId));
        Assertions.assertTrue(moodRepository.findLast(userId, 10).isEmpty());
    }

    /**
     * Проверяет возврат назад из {@link NoteState} в {@link SphereState}.
     */
    @Test
    void testHandleBackFromNoteToSphere() {
        startDialog();
        send("7");
        send("Дела");

        BotResponse response = send("/back");

        Assertions.assertEquals("""
                Выберете сферу из предложенных:
                Дела, Общение, Здоровье, Отдых
                """, response.text()
        );

        SphereState state = Assertions.assertInstanceOf(SphereState.class, currentState());
        Assertions.assertEquals(7, state.getScore());
    }

    /**
     * Проверяет возврат назад из {@link PreviewState} в {@link NoteState}.
     */
    @Test
    void testHandleBackFromPreviewToNote() {
        startDialog();
        send("7");
        send("Дела");
        send("заметка");

        BotResponse response = send("/back");

        Assertions.assertEquals("Добавьте заметку или отправьте /skip", response.text());

        NoteState state = Assertions.assertInstanceOf(NoteState.class, currentState());
        Assertions.assertEquals(7, state.getScore());
        Assertions.assertEquals(Sphere.WORK, state.getSphere());
    }

    /**
     * Проверяет сообщение о первом шаге при {@code /back} в {@link ScoreState}.
     */
    @Test
    void testHandleBackFromScoreReturnsError() {
        startDialog();

        BotResponse response = send("/back");

        Assertions.assertEquals("❌ Вы на первом шаге, вернуться назад нельзя.", response.text());
        Assertions.assertInstanceOf(ScoreState.class, currentState());
    }

    /**
     * Проверяет, что произвольный текст на шаге {@link PreviewState} повторяет подсказку.
     */
    @Test
    void testHandleInvalidInputOnPreview() {
        startDialog();
        send("7");
        send("Дела");
        send("заметка");

        BotResponse response = send("что то странное");

        Assertions.assertEquals(
                "Пожалуйста, подтвердите запись с помощью /approve или отмените через /reject.",
                response.text()
        );
        Assertions.assertInstanceOf(PreviewState.class, currentState());
    }

    /**
     * Проверяет выбор сферы и переход из {@link SphereState} в {@link NoteState}.
     */
    @Test
    void testHandleValidSphereTransitionsToNote() {
        startDialog();
        send("5");

        BotResponse response = send("Здоровье");

        Assertions.assertEquals("Добавьте заметку или отправьте /skip", response.text());

        NoteState state = Assertions.assertInstanceOf(NoteState.class, currentState());
        Assertions.assertEquals(5, state.getScore());
        Assertions.assertEquals(Sphere.HEALTH, state.getSphere());
    }

    /**
     * Проверяет, что неизвестная сфера оставляет пользователя в {@link SphereState}.
     */
    @Test
    void testHandleInvalidSphereStaysOnSphere() {
        startDialog();
        send("5");

        BotResponse response = send("Работа");

        Assertions.assertEquals(
                "❌Ошибка: НЕОБХОДИМО выбрать только из предложенных сфер.",
                response.text()
        );
        Assertions.assertInstanceOf(SphereState.class, currentState());
    }

    /**
     * Проверяет возврат назад из {@link SphereState} в {@link ScoreState}.
     */
    @Test
    void testHandleBackFromSphereToScore() {
        startDialog();
        send("5");

        BotResponse response = send("/back");

        Assertions.assertEquals("Введите оценку от 1 до 10", response.text());
        Assertions.assertInstanceOf(ScoreState.class, currentState());
    }

    /**
     * Проверяет, что {@code /approve} и {@code /reject} на шаге {@link SphereState}
     * возвращают сообщение о неизвестной команде.
     */
    @Test
    void testHandleApproveRejectOnSphereReturnsUnknownCommand() {
        startDialog();
        send("5");

        Assertions.assertEquals("❌ Неизвестная команда. Доступны: /skip, /back, /exit",
                send("/approve").text()
        );
        Assertions.assertEquals("❌ Неизвестная команда. Доступны: /skip, /back, /exit",
                send("/reject").text()
        );
        Assertions.assertInstanceOf(SphereState.class, currentState());
    }

    /**
     * Проверяет распознавание сферы независимо от регистра и пробелов.
     *
     * @param sphereInput введённое название сферы
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "Дела",
            "дела",
            "ДЕЛА",
            "дЕлА",
            " Дела ",
            "   дела   "
    })
    void testHandleValidSphereWithWhitespaceAndCaseTransitionsToNote(String sphereInput) {
        startDialog();
        send("5");

        BotResponse response = send(sphereInput);

        Assertions.assertEquals("Добавьте заметку или отправьте /skip", response.text());
        Assertions.assertInstanceOf(NoteState.class, currentState());
    }

    /**
     * Проверяет, что неизвестная команда в {@link NoteState} не меняет состояние.
     */
    @Test
    void testHandleUnknownCommandOnNoteStaysOnNote() {
        startDialog();
        send("7");
        send("дела");

        BotResponse response = send("/unknown");

        Assertions.assertEquals(
                "❌ Неизвестная команда. Доступны: /skip, /back, /exit",
                response.text()
        );
        Assertions.assertInstanceOf(NoteState.class, currentState());
    }

    /**
     * Проверяет граничные оценки и пробелы по краям в {@link ScoreState}.
     *
     * @param input         введённая оценка
     * @param expectedScore ожидаемая сохранённая оценка
     */
    @ParameterizedTest
    @CsvSource({
            "1, 1",
            "10, 10",
            "'  7  ', 7"
    })
    void testHandleValidBoundaryAndTrimmedScore(String input, int expectedScore) {
        startDialog();

        BotResponse response = send(input);

        Assertions.assertEquals("""
                Выберете сферу из предложенных:
                Дела, Общение, Здоровье, Отдых
                """, response.text()
        );

        SphereState state = Assertions.assertInstanceOf(SphereState.class, currentState());
        Assertions.assertEquals(expectedScore, state.getScore());
    }

    /**
     * Проверяет, что {@code /approve} работает в любом регистре и с пробелами.
     */
    @Test
    void testHandleApproveIgnoresCaseAndWhitespace() {
        startDialog();
        send("7");
        send("дела");
        send("заметка");

        BotResponse response = send("  /APPROVE  ");

        Assertions.assertEquals("✅ Запись сохранена.", response.text());
        Assertions.assertFalse(sessionStore.hasSession(userId));
        Assertions.assertEquals(1, moodRepository.findLast(userId, 10).size());
    }

    /**
     * Проверяет, что {@code /reject} работает в любом регистре и с пробелами.
     */
    @Test
    void testHandleRejectIgnoresCase() {
        startDialog();
        send("7");
        send("дела");
        send("заметка");

        BotResponse response = send("  /ReJeCt ");

        Assertions.assertEquals("Сессия завершена без сохранения отметки", response.text());
        Assertions.assertFalse(sessionStore.hasSession(userId));
        Assertions.assertTrue(moodRepository.findLast(userId, 10).isEmpty());
    }

    /**
     * Проверяет, что {@code /back} работает в любом регистре и с пробелами.
     */
    @Test
    void testHandleBackIgnoresCase() {
        startDialog();
        send("7");
        send("дела");

        BotResponse response = send("  /BaCk  ");

        Assertions.assertEquals("""
                Выберете сферу из предложенных:
                Дела, Общение, Здоровье, Отдых
                """, response.text()
        );
        Assertions.assertInstanceOf(SphereState.class, currentState());
    }

    /**
     * Проверяет полное редактирование всех полей через {@code /back} и сохранение.
     */
    @Test
    void testHandleEditAllFieldsViaBackSavesUpdatedEntry() {
        startDialog();
        send("7");
        send("дела");
        send("старая заметка");

        // PREVIEW → NOTE → SPHERE → SCORE
        send("/back");
        send("/back");
        send("/back");

        send("9");
        send("отдых");
        send("новая заметка");

        BotResponse response = send("/approve");

        Assertions.assertEquals("✅ Запись сохранена.", response.text());
        Assertions.assertFalse(sessionStore.hasSession(userId));

        List<MoodEntry> entries = moodRepository.findLast(userId, 10);
        Assertions.assertEquals(1, entries.size());

        MoodEntry saved = entries.getFirst();
        Assertions.assertEquals(9, saved.score());
        Assertions.assertEquals(Sphere.REST, saved.sphere());
        Assertions.assertEquals("новая заметка", saved.note());
    }

    /**
     * Проверяет, что пустая строка в {@link ScoreState} оставляет пользователя на шаге оценки.
     */
    @Test
    void testHandleEmptyTextStaysOnScore() {
        startDialog();

        BotResponse response = send("");

        Assertions.assertEquals(
                "❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                response.text()
        );
        Assertions.assertInstanceOf(ScoreState.class, currentState());
    }

    /**
     * Проверяет отклонение {@code null}-зависимостей в конструкторе {@link CheckinEntryState}.
     */
    @Test
    void testConstructorRejectsNullDependencies() {
        Assertions.assertEquals(
                "sessionStore не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> new CheckinEntryState(null, moodRepository, clock, keyboardFactory)
                ).getMessage()
        );
        Assertions.assertEquals(
                "moodRepository не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> new CheckinEntryState(sessionStore, null, clock, keyboardFactory)
                ).getMessage()
        );
        Assertions.assertEquals(
                "clock не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> new CheckinEntryState(sessionStore, moodRepository, null, keyboardFactory)
                ).getMessage()
        );
        Assertions.assertEquals(
                "keyboardFactory не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> new CheckinEntryState(sessionStore, moodRepository, clock, null)
                ).getMessage()
        );
    }

    /**
     * Проверяет отклонение {@code null}-аргументов в {@link DialogState#handle(UUID, String)}.
     */
    @Test
    void testHandleRejectsNullArguments() {
        Assertions.assertEquals(
                "userId не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> entryState.handle(null, "")
                ).getMessage()
        );
        Assertions.assertEquals(
                "input не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> entryState.handle(userId, null)
                ).getMessage()
        );

        startDialog();
        Assertions.assertEquals(
                "input не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> currentState().handle(userId, null)
                ).getMessage()
        );
    }

    /**
     * Запускает диалог чекина через {@link CheckinEntryState}.
     *
     * @return первый ответ диалога
     */
    private BotResponse startDialog() {
        return entryState.handle(userId, "");
    }

    /**
     * Передаёт ввод текущему состоянию пользователя из хранилища.
     *
     * @param input текст сообщения или значение нажатой кнопки
     * @return ответ текущего состояния
     */
    private BotResponse send(String input) {
        return currentState().handle(userId, input);
    }

    /**
     * Возвращает текущее активное состояние пользователя из хранилища.
     *
     * @return текущее состояние
     */
    private DialogState currentState() {
        return sessionStore.findById(userId)
                .orElseThrow(() -> new AssertionError("Ожидалось активное состояние чекина"));
    }

    /**
     * Строит ожидаемый текст карточки предпросмотра.
     *
     * @param score  оценка настроения
     * @param sphere название сферы
     * @param note   текст заметки; пустая строка означает отсутствие заметки
     * @return ожидаемый текст предпросмотра
     */
    private String preview(int score, String sphere, String note) {
        return """
                📋 Предпросмотр карточки:
                • Оценка: %d/10
                • Сфера: %s
                • Заметка:%s
                Подтвердите запись:
                /approve — сохранить
                /reject — отменить
                """.formatted(score, sphere, note.isEmpty() ? "" : " " + note);
    }
}
