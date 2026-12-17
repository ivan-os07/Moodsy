package ru.urfu.service.fsm.verify;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.InMemorySessionStore;
import ru.urfu.service.link.AccountMerger;
import ru.urfu.service.link.LinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.util.UUID;

/**
 * Тестирование состояний диалога привязки новой платформы:
 * {@link VerifyEntryState} и {@link VerifyCodeState}.
 */
class VerifyStatesTest {

    /**
     * Ожидаемый первый шаг диалога.
     */
    private static final String CODE_WAIT =
            "Для привязки новой платформы введите код";

    /**
     * Ожидаемое сообщение об успешной привязке.
     */
    private static final String SUCCESS_MESSAGE =
            "Платформа успешно привязана";

    /**
     * Ожидаемое сообщение о неверном коде.
     */
    private static final String CODE_ERROR =
            "Ошибка неверный код";

    /**
     * Ожидаемое сообщение о попытке привязки к самому себе.
     */
    private static final String SELF_LINK_ERROR =
            "Ошибка: нельзя привязать аккаунт к самому себе";

    /**
     * Ожидаемое сообщение о конфликте платформ.
     */
    private static final String CONFLICT_ERROR =
            "Ошибка: эта платформа уже привязана к аккаунту";

    /**
     * Ожидаемое сообщение о выходе из режима привязки.
     */
    private static final String EXITED_MESSAGE =
            "Вы вышли из режима добавления платформы";

    /**
     * Хранилище состояний диалогов.
     */
    private InMemorySessionStore sessionStore;

    /**
     * Хранилище одноразовых кодов.
     */
    private LinkCodeStore linkCodeStore;

    /**
     * Идентификатор владельца кода.
     */
    private UUID ownerId;

    /**
     * Идентификатор пользователя, привязывающего платформу.
     */
    private UUID joiningId;

    /**
     * Одноразовый код привязки.
     */
    private UUID code;

    /**
     * Входное состояние диалога привязки.
     */
    private VerifyEntryState entryState;

    /**
     * Состояние ожидания кода привязки.
     */
    private VerifyCodeState codeState;

    /**
     * Инициализирует хранилища и состояния привязки с успешным слиянием.
     */
    @BeforeEach
    void setUp() {
        sessionStore = new InMemorySessionStore();
        linkCodeStore = new LinkCodeStore();
        ownerId = UUID.fromString("00000000-0000-0000-0000-000000000301");
        joiningId = UUID.fromString("00000000-0000-0000-0000-000000000302");
        code = UUID.fromString("00000000-0000-0000-0000-000000000401");
        LinkService linkService = createLinkService(true);
        VerifyKeyboardFactory keyboardFactory = new VerifyKeyboardFactory();
        entryState = new VerifyEntryState(sessionStore, linkService, keyboardFactory);
        codeState = new VerifyCodeState(sessionStore, linkService, keyboardFactory);
    }

    /**
     * Создаёт {@link LinkService} с заданным результатом слияния аккаунтов.
     *
     * @param mergeResult результат слияния
     * @return сервис привязки платформ
     */
    private LinkService createLinkService(boolean mergeResult) {
        AccountMerger accountMerger = (_, _) -> mergeResult;
        return new LinkService(linkCodeStore, accountMerger);
    }

    /**
     * Проверяет, что входное состояние запрашивает код и сохраняет {@link VerifyCodeState}.
     */
    @Test
    void testEntryReturnsCodePromptAndSavesCodeState() {
        BotResponse response = entryState.handle(joiningId, "");

        Assertions.assertEquals(CODE_WAIT, response.text());
        Assertions.assertNull(response.keyboard());

        DialogState saved = sessionStore.findById(joiningId).orElseThrow();
        Assertions.assertInstanceOf(VerifyCodeState.class, saved);
    }

    /**
     * Проверяет, что успешный код завершает диалог и удаляет код.
     */
    @Test
    void testHandleValidCodeFinishesDialogAndRemovesCode() {
        linkCodeStore.putIfAbsent(code, ownerId);
        sessionStore.save(joiningId, codeState);

        BotResponse response = codeState.handle(joiningId, "  " + code + "  ");

        Assertions.assertEquals(SUCCESS_MESSAGE, response.text());
        Assertions.assertNull(response.keyboard());
        Assertions.assertFalse(sessionStore.hasSession(joiningId));
        Assertions.assertTrue(linkCodeStore.find(code).isEmpty());
    }

    /**
     * Проверяет, что пустой, нечисловой и неизвестный код
     * оставляют пользователя в {@link VerifyCodeState} с кнопкой выхода.
     */
    @Test
    void testHandleInvalidCodeKeepsDialog() {
        String[] invalidCodes = {
                "",
                "   ",
                "не-код",
                UUID.randomUUID().toString()
        };

        sessionStore.save(joiningId, codeState);
        for (String invalidCode : invalidCodes) {
            BotResponse response = codeState.handle(joiningId, invalidCode);

            Assertions.assertEquals(CODE_ERROR, response.text());
            Assertions.assertNotNull(response.keyboard());
            Assertions.assertSame(codeState, sessionStore.findById(joiningId).orElseThrow());
        }
    }

    /**
     * Проверяет, что код нельзя использовать для привязки к самому себе.
     */
    @Test
    void testHandleSelfLinkKeepsCodeAndDialog() {
        linkCodeStore.putIfAbsent(code, joiningId);
        sessionStore.save(joiningId, codeState);

        BotResponse response = codeState.handle(joiningId, code.toString());

        Assertions.assertEquals(SELF_LINK_ERROR, response.text());
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertTrue(sessionStore.hasSession(joiningId));
        Assertions.assertEquals(joiningId, linkCodeStore.find(code).orElseThrow());
    }

    /**
     * Проверяет, что конфликт платформ не удаляет код
     * и оставляет пользователя в диалоге.
     */
    @Test
    void testHandlePlatformConflictKeepsCodeAndDialog() {
        VerifyCodeState conflictCodeState = new VerifyCodeState(
                sessionStore, createLinkService(false), new VerifyKeyboardFactory()
        );
        linkCodeStore.putIfAbsent(code, ownerId);
        sessionStore.save(joiningId, conflictCodeState);

        BotResponse response = conflictCodeState.handle(joiningId, code.toString());

        Assertions.assertEquals(CONFLICT_ERROR, response.text());
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertTrue(sessionStore.hasSession(joiningId));
        Assertions.assertEquals(ownerId, linkCodeStore.find(code).orElseThrow());
    }

    /**
     * Проверяет, что кнопка выхода завершает диалог.
     */
    @Test
    void testHandleExitActionFinishesDialog() {
        sessionStore.save(joiningId, codeState);

        BotResponse response = codeState.handle(joiningId, VerifyKeyboardFactory.EXIT_MODE_ACTION);

        Assertions.assertEquals(EXITED_MESSAGE, response.text());
        Assertions.assertFalse(sessionStore.hasSession(joiningId));
    }

    /**
     * Проверяет, что конструкторы состояний отклоняют {@code null}-аргументы.
     */
    @Test
    void testConstructorsRejectNullArguments() {
        LinkService linkService = createLinkService(true);
        VerifyKeyboardFactory keyboardFactory = new VerifyKeyboardFactory();

        Assertions.assertEquals(
                "sessionStore не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> new VerifyEntryState(null, linkService, keyboardFactory)
                ).getMessage()
        );
        Assertions.assertEquals(
                "linkService не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> new VerifyCodeState(sessionStore, null, keyboardFactory)
                ).getMessage()
        );
        Assertions.assertEquals(
                "keyboardFactory не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> new VerifyCodeState(sessionStore, linkService, null)
                ).getMessage()
        );
    }

    /**
     * Проверяет, что {@code handle} отклоняет {@code null}-аргументы.
     */
    @Test
    void testHandleRejectsNullArguments() {
        Assertions.assertEquals(
                "userId не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> codeState.handle(null, "123")
                ).getMessage()
        );
        Assertions.assertEquals(
                "input не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> codeState.handle(joiningId, null)
                ).getMessage()
        );
    }
}
