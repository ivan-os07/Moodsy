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
import ru.urfu.repository.InMemoryMoodRepository;
import ru.urfu.service.fsm.InMemorySessionStore;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Тестирование конечного автомата checkin
 */
class CheckinHandlerTest {

    /**
     * Репозиторий записей настроения в памяти.
     */
    private InMemoryMoodRepository moodRepository;

    /**
     * Источник фиксированного времени для тестов.
     */
    private Clock clock;

    /**
     * Тестируемый FSM-сервис.
     */
    private CheckinHandler service;

    /**
     * Идентификатор тестового пользователя.
     */
    private UUID userId;

    /**
     * Хранилище открытых сессий диалогов.
     */
    private InMemorySessionStore sessionStore;

    /**
     * Создаёт сервис на in-memory зависимостях и фиксированном времени.
     */
    @BeforeEach
    void setUp() {
        moodRepository = new InMemoryMoodRepository();
        sessionStore = new InMemorySessionStore();
        clock = Clock.fixed(Instant.parse("2026-11-02T12:00:00Z"), ZoneOffset.UTC);
        service = new CheckinHandler(moodRepository, clock, new CheckinKeyboardFactory(), sessionStore);
        userId = UUID.randomUUID();
    }

    /**
     * Проверяет, что старт чекина создаёт сессию на шаге SCORE и возвращает приглашение.
     */
    @Test
    void testStartCreatesSessionAndAsksForScore() {
        BotResponse result = service.start(userId);

        Assertions.assertEquals(
                "Введите оценку от 1 до 10",
                result.text()
        );
        Assertions.assertTrue(result.keyboard().isPresent());

        CheckinSession session = currentSession();

        Assertions.assertEquals(userId, session.userId());
        Assertions.assertEquals(CheckinStep.SCORE, session.step());
        Assertions.assertEquals(0, session.score());
        Assertions.assertNull(session.sphere());
        Assertions.assertEquals("", session.note());
    }

    /**
     * Ввод оценки на шаге SCORE (переход к SPHERE)
     * Пользователь начал чекин и отправляет число, например "7".
     */
    @Test
    void testHandleValidScoreSavesScoreAndAsksForSphere() {
        startDialog();

        BotResponse result = send("7");

        Assertions.assertEquals("""
                Выберите сферу из предложенных:
                Дела, Общение, Здоровье, Отдых
                """, result.text()
        );

        CheckinSession session = currentSession();

        Assertions.assertEquals(7, session.score());
        Assertions.assertEquals(CheckinStep.SPHERE, session.step());
    }

    /**
     * Ввод невалидного значения(строки) на шаге SCORE → ошибка, остаёмся на SCORE
     * Пользователь начал чекин и отправляет строку, например "abc".
     */
    @Test
    void testHandleInvalidScoreStringAndStayOnScore() {
        startDialog();

        Assertions.assertEquals("❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                send("abc").text()
        );
        Assertions.assertEquals("❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                send("").text()
        );

        // Остаемся на SCORE
        Assertions.assertEquals(CheckinStep.SCORE, currentSession().step());
    }

    /**
     * Ввод невалидного значения(не из диапазона) на шаге SCORE → ошибка, остаёмся на SCORE
     * Пользователь начал чекин и отправляет число не из диапазона, например "11".
     */
    @Test
    void testHandleInvalidScoreIntAndStayOnScore() {
        startDialog();

        Assertions.assertEquals("❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                send("0").text()
        );
        Assertions.assertEquals("❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                send("11").text()
        );
        Assertions.assertEquals("❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                send("100").text()
        );

        // Остаемся на SCORE
        Assertions.assertEquals(CheckinStep.SCORE, currentSession().step());
    }

    /**
     * Успешный ввод строки для заметки на шаге NOTE → сохраняет заметку, переход в PREVIEW
     */
    @Test
    void testHandleValidNote() {
        startDialog();
        send("7");
        send("Дела");

        BotResponse result = send("очень много тикетов");

        Assertions.assertEquals(preview(7, "Дела", "очень много тикетов"),
                result.text()
        );

        CheckinSession session = currentSession();
        Assertions.assertEquals(CheckinStep.PREVIEW, session.step());
        Assertions.assertEquals("очень много тикетов", session.note());
    }

    /**
     * Успешный ввод пустой строки(=команде skip) на шаге NOTE → пустая заметка, переход в PREVIEW
     */
    @Test
    void testHandleValidEmptyNote() {
        startDialog();
        send("7");
        send("Дела");

        BotResponse result = send("");

        Assertions.assertEquals(preview(7, "Дела", ""), result.text());

        CheckinSession session = currentSession();
        Assertions.assertEquals(CheckinStep.PREVIEW, session.step());
        Assertions.assertEquals("", session.note());
    }

    /**
     * Успешный ввод команды skip на шаге NOTE → пустая заметка, переход в PREVIEW
     */
    @Test
    void testHandleValidCmdSkip() {
        startDialog();
        send("7");
        send("Дела");

        BotResponse result = send("/skip");

        Assertions.assertEquals(preview(7, "Дела", ""), result.text());

        CheckinSession session = currentSession();
        Assertions.assertEquals(CheckinStep.PREVIEW, session.step());
        Assertions.assertEquals("", session.note());
    }

    /**
     * Неуспешный ввод команды skip на шаге не NOTE, и не на PREVIEW → сообщение об ошибке
     */
    @Test
    void testHandleInvalidCmdSkipNotPreview() {
        String expected = "❌ Ошибка: команда /skip доступна только при вводе заметки.";

        // Например, на шаге SCORE
        startDialog();
        BotResponse result = send("/skip");

        Assertions.assertEquals(expected, result.text());
        Assertions.assertEquals(CheckinStep.SCORE, currentSession().step());
    }

    /**
     * Неуспешный ввод команды skip на шаге PREVIEW → сообщение об ошибке и доступные шаги
     */
    @Test
    void testHandleInvalidCmdSkipPreview() {
        String expected = """
                ❌ Ошибка: команда /skip доступна только при вводе заметки.
                Пожалуйста, подтвердите запись с помощью /approve или отмените через /reject.""";

        // Идем к шагу PREVIEW
        startDialog();
        send("1");
        send("Дела");
        send("ZAMETKA");

        BotResponse result = send("/skip");

        Assertions.assertEquals(expected, result.text());
        Assertions.assertEquals(CheckinStep.PREVIEW, currentSession().step());
    }

    /**
     * Сохранение заметки при использовании /approve на шаге PREVIEW → сохраняет MoodEntry, удаляет сессию
     */
    @Test
    void testHandleValidSave() {
        startDialog();
        send("7");
        send("Дела");
        send("заметка");

        BotResponse result = send("/approve");

        Assertions.assertEquals("✅ Запись сохранена.", result.text());
        Assertions.assertTrue(result.keyboard().isEmpty());
        Assertions.assertFalse(sessionStore.hasSession(userId));

        // Проверяем, что запись появилась в репозитории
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
     * Отмена записи по команде /reject на шаге PREVIEW: сессия удаляется, запись не сохраняется.
     */
    @Test
    void testHandleRejectCancelsSessionWithoutSaving() {
        startDialog();
        send("7");
        send("Дела");
        send("заметка");

        BotResponse result = send("/reject");

        Assertions.assertEquals("Сессия завершена без сохранения отметки",
                result.text()
        );
        Assertions.assertFalse(sessionStore.hasSession(userId));
        Assertions.assertTrue(moodRepository.findLast(userId, 1).isEmpty());
    }

    /**
     * Возврат назад с шага NOTE на шаг SCORE по команде /back.
     */
    @Test
    void testHandleBackFromNoteToScore() {
        startDialog();
        send("7");
        send("Дела");

        BotResponse toSphere = send("/back");
        BotResponse toScore = send("/back");

        Assertions.assertEquals("""
                Выберите сферу из предложенных:
                Дела, Общение, Здоровье, Отдых
                """, toSphere.text()
        );
        Assertions.assertEquals("Введите оценку от 1 до 10", toScore.text());
        Assertions.assertEquals(CheckinStep.SCORE, currentSession().step());
    }

    /**
     * Возврат назад с шага PREVIEW на шаг NOTE по команде /back.
     */
    @Test
    void testHandleBackFromPreviewToNote() {
        startDialog();
        send("7");
        send("Дела");
        send("заметка");

        BotResponse result = send("/back");

        Assertions.assertEquals("Добавьте заметку или отправьте /skip", result.text());
        Assertions.assertEquals(CheckinStep.NOTE, currentSession().step());
    }

    /**
     * Попытка возврата назад с начального шага SCORE: возвращает ошибку и остаётся на SCORE.
     */
    @Test
    void testHandleBackFromScoreReturnsError() {
        startDialog();

        BotResponse result = send("/back");

        Assertions.assertEquals("❌ Вы на первом шаге, вернуться назад нельзя.",
                result.text()
        );
        Assertions.assertEquals(CheckinStep.SCORE, currentSession().step());
    }

    /**
     * Некорректный ввод на шаге PREVIEW: напоминает о доступных командах.
     */
    @Test
    void testHandleInvalidInputOnPreview() {
        startDialog();
        send("7");
        send("Дела");
        send("заметка");

        BotResponse result = send("что-то другое");

        Assertions.assertEquals(
                "Пожалуйста, подтвердите запись с помощью /approve или отмените через /reject.",
                result.text()
        );
        Assertions.assertEquals(CheckinStep.PREVIEW, currentSession().step());
    }

    /**
     * Успешный ввод каждой валидной сферы на шаге SPHERE → переход к NOTE.
     */
    @Test
    void testHandleValidSphereTransitionsToNote() {
        List<String> spheres = List.of("Дела", "Общение", "Здоровье", "Отдых");

        // Проверяем все 4 сферы
        for (String sphere : spheres) {
            startDialog();
            send("7");

            BotResponse result = send(sphere);

            Assertions.assertEquals("Добавьте заметку или отправьте /skip",
                    result.text()
            );

            CheckinSession session = currentSession();
            Assertions.assertEquals(CheckinStep.NOTE, session.step());
            Assertions.assertEquals(sphere, session.sphere().getDisplayName());
            Assertions.assertEquals(7, session.score());
        }
    }

    /**
     * Ввод неизвестной сферы на шаге SPHERE → ошибка, остаёмся на SPHERE.
     */
    @Test
    void testHandleInvalidSphereStaysOnSphere() {
        startDialog();
        send("5");

        BotResponse result = send("Спорт");

        Assertions.assertEquals(
                "❌Ошибка: НЕОБХОДИМО выбрать только из предложенных сфер.",
                result.text()
        );
        Assertions.assertEquals(CheckinStep.SPHERE, currentSession().step());
    }

    /**
     * Команда /back на шаге SPHERE → возврат на SCORE, оценка сохраняется.
     */
    @Test
    void testHandleBackFromSphereToScore() {
        startDialog();
        send("5");

        BotResponse result = send("/back");

        Assertions.assertEquals("Введите оценку от 1 до 10", result.text());

        CheckinSession session = currentSession();
        Assertions.assertEquals(CheckinStep.SCORE, session.step());
        Assertions.assertEquals(5, session.score());
        Assertions.assertNull(session.sphere());
    }

    /**
     * Команда /skip на шаге SPHERE → ошибка, остаёмся на SPHERE.
     */
    @Test
    void testHandleSkipOnSphereReturnsError() {
        startDialog();
        send("5");

        BotResponse result = send("/skip");

        Assertions.assertEquals(
                "❌ Ошибка: команда /skip доступна только при вводе заметки.",
                result.text()
        );
        Assertions.assertEquals(CheckinStep.SPHERE, currentSession().step());
    }

    /**
     * Команды /approve и /reject на шаге SPHERE → ошибка неизвестной команды, остаёмся на SPHERE.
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

        Assertions.assertEquals(CheckinStep.SPHERE, currentSession().step());
    }

    /**
     * Ввод сферы с пробелами и в разном регистре на шаге SPHERE переводит на шаг NOTE.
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

        BotResponse result = send(sphereInput);

        Assertions.assertEquals("Добавьте заметку или отправьте /skip",
                result.text()
        );
        Assertions.assertEquals(CheckinStep.NOTE, currentSession().step());
    }

    /**
     * Неизвестная команда на шаге NOTE возвращает ошибку и не меняет шаг.
     */
    @Test
    void testHandleUnknownCommandOnNoteStaysOnNote() {
        startDialog();
        send("7");
        send("дела");

        BotResponse result = send("/unknown");

        Assertions.assertEquals(
                "❌ Неизвестная команда. Доступны: /skip, /back, /exit",
                result.text()
        );

        Assertions.assertEquals(CheckinStep.NOTE, currentSession().step());
    }

    /**
     * Граничные оценки и оценка с пробелами по краям принимаются и переводят на шаг SPHERE.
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

        BotResponse result = send(input);

        Assertions.assertEquals("""
                Выберите сферу из предложенных:
                Дела, Общение, Здоровье, Отдых
                """, result.text()
        );

        CheckinSession session = currentSession();

        Assertions.assertEquals(expectedScore, session.score());
        Assertions.assertEquals(CheckinStep.SPHERE, session.step());
    }

    /**
     * Команда /approve работает независимо от регистра и пробелов по краям.
     */
    @Test
    void testHandleApproveIgnoresCaseAndWhitespace() {
        startDialog();
        send("8");
        send("дела");
        send("заметка");

        BotResponse result = send("  /APPROVE  ");

        Assertions.assertEquals("✅ Запись сохранена.", result.text());
        Assertions.assertEquals(1, moodRepository.findLast(userId, 10).size());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Команда /reject работает независимо от регистра.
     */
    @Test
    void testHandleRejectIgnoresCase() {
        startDialog();
        send("8");
        send("дела");
        send("заметка");

        BotResponse result = send("/ReJeCt");

        Assertions.assertEquals("Сессия завершена без сохранения отметки",
                result.text()
        );
        Assertions.assertTrue(moodRepository.findLast(userId, 10).isEmpty());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Команда /back работает независимо от регистра.
     */
    @Test
    void testHandleBackIgnoresCase() {
        startDialog();
        send("8");

        BotResponse result = send("/Back");

        Assertions.assertEquals("Введите оценку от 1 до 10", result.text());

        CheckinSession session = currentSession();
        Assertions.assertEquals(CheckinStep.SCORE, session.step());
        Assertions.assertEquals(8, session.score());
    }

    /**
     * Возврат через /back на всех шагах позволяет изменить оценку, сферу и заметку
     * перед сохранением записи.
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

        BotResponse result = send("/approve");

        Assertions.assertEquals("✅ Запись сохранена.", result.text());
        Assertions.assertFalse(sessionStore.hasSession(userId));

        List<MoodEntry> entries = moodRepository.findLast(userId, 10);

        Assertions.assertEquals(1, entries.size());

        MoodEntry saved = entries.getFirst();

        Assertions.assertEquals(9, saved.score());
        Assertions.assertEquals(Sphere.REST, saved.sphere());
        Assertions.assertEquals("новая заметка", saved.note());
    }

    /**
     * Передача {@code null} вместо репозитория вызывает {@link NullPointerException}.
     */
    @Test
    void testConstructorRejectsNullMoodRepository() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new CheckinHandler(null, clock, new CheckinKeyboardFactory(), sessionStore)
        );

        Assertions.assertEquals("moodRepository не может быть null", exception.getMessage());
    }

    /**
     * Передача {@code null} вместо часов вызывает {@link NullPointerException}.
     */
    @Test
    void testConstructorRejectsNullClock() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new CheckinHandler(moodRepository, null, new CheckinKeyboardFactory(), sessionStore)
        );

        Assertions.assertEquals("clock не может быть null", exception.getMessage());
    }

    /**
     * Передача {@code null} вместо фабрики клавиатур вызывает {@link NullPointerException}.
     */
    @Test
    void testConstructorRejectsNullKeyboardFactory() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new CheckinHandler(moodRepository, clock, null, sessionStore)
        );

        Assertions.assertEquals("keyboardFactory не может быть null", exception.getMessage());
    }

    /**
     * Передача {@code null} вместо хранилища сессий вызывает {@link NullPointerException}.
     */
    @Test
    void testConstructorRejectsNullSessionStore() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new CheckinHandler(moodRepository, clock, new CheckinKeyboardFactory(), null)
        );

        Assertions.assertEquals("sessionStore не может быть null", exception.getMessage());
    }

    /**
     * Старт диалога с {@code null}-идентификатором вызывает {@link NullPointerException}.
     */
    @Test
    void testStartRejectsNullUserId() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> service.start(null)
        );

        Assertions.assertEquals("userId не может быть null", exception.getMessage());
    }

    /**
     * Обработка сообщения с {@code null}-сессией вызывает {@link NullPointerException}.
     */
    @Test
    void testHandleRejectsNullSession() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> service.handle(null, "7")
        );

        Assertions.assertEquals("session не может быть null", exception.getMessage());
    }

    /**
     * {@code null} вместо текста сообщения обрабатывается как пустая строка.
     */
    @Test
    void testHandleNullTextStaysOnScore() {
        startDialog();

        BotResponse result = send(null);

        Assertions.assertEquals(
                "❌ Ошибка: оценка настроения должна быть числом от 1 до 10.",
                result.text()
        );
        Assertions.assertEquals(CheckinStep.SCORE, currentSession().step());
    }

    /**
     * Запускает новый диалог чекина, сохраняя начальную сессию в хранилище.
     */
    private void startDialog() {
        service.start(userId);
    }

    /**
     * Передаёт ввод в текущую сессию из хранилища.
     *
     * @param input текст сообщения или значение нажатой кнопки
     * @return ответ бота на текущий шаг
     */
    private BotResponse send(String input) {
        CheckinSession session = currentSession();
        return service.handle(session, input);
    }

    /**
     * Возвращает текущую сессию чекина из хранилища.
     *
     * @return текущая сессия чекина
     * @throws AssertionError если активная сессия не найдена
     */
    private CheckinSession currentSession() {
        return (CheckinSession) sessionStore.findById(userId)
                .orElseThrow(() -> new AssertionError("Ожидалась активная сессия чекина"));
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
