package ru.urfu.service.fsm.verify;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.service.fsm.StepTransition;
import ru.urfu.service.fsm.UserSession;
import ru.urfu.service.link.AccountMerger;
import ru.urfu.service.link.InMemoryLinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.util.UUID;

/**
 * Тестирование диалога привязки новой платформы.
 */
class VerifyFsmHandlerTest {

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
     * Хранилище одноразовых кодов.
     */
    private InMemoryLinkCodeStore linkCodeStore;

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
     * Тестируемый обработчик диалога.
     */
    private VerifyFsmHandler handler;

    /**
     * Создаёт обработчик с успешным слиянием аккаунтов.
     */
    @BeforeEach
    void setUp() {
        linkCodeStore = new InMemoryLinkCodeStore();
        ownerId = UUID.fromString("00000000-0000-0000-0000-000000000301");
        joiningId = UUID.fromString("00000000-0000-0000-0000-000000000302");
        code = UUID.fromString("00000000-0000-0000-0000-000000000401");
        handler = createHandler(true);
    }

    /**
     * Создаёт обработчик с заданным результатом слияния аккаунтов.
     *
     * @param mergeResult результат слияния
     * @return обработчик диалога привязки
     */
    private VerifyFsmHandler createHandler(boolean mergeResult) {
        AccountMerger accountMerger = (ownerUserId, joiningUserId) -> mergeResult;
        return new VerifyFsmHandler(
                new LinkService(linkCodeStore, accountMerger),
                new VerifyKeyboardFactory()
        );
    }

    /**
     * Проверяет, что старт диалога возвращает приглашение ввести код
     * и создаёт сессию привязки.
     */
    @Test
    void testStartReturnsCodePromptAndSession() {
        StepTransition transition = handler.start(joiningId);

        Assertions.assertEquals(CODE_WAIT, transition.response().text());
        Assertions.assertTrue(transition.response().keyboard().isEmpty());

        UserSession session = transition.nextSession().orElseThrow();

        Assertions.assertInstanceOf(VerifySession.class, session);
        Assertions.assertEquals(joiningId, session.userId());
    }

    /**
     * Проверяет, что успешный код завершает диалог и удаляет код.
     */
    @Test
    void testHandleValidCodeFinishesDialogAndRemovesCode() {
        linkCodeStore.putIfAbsent(code, ownerId);

        StepTransition transition = handler.handle(
                new VerifySession(joiningId),
                "  " + code + "  "
        );

        Assertions.assertEquals(SUCCESS_MESSAGE, transition.response().text());
        Assertions.assertTrue(transition.response().keyboard().isEmpty());
        Assertions.assertTrue(transition.nextSession().isEmpty());
        Assertions.assertTrue(linkCodeStore.find(code).isEmpty());
    }

    /**
     * Проверяет, что пустой, нечисловой и неизвестный код
     * оставляют пользователя в диалоге с кнопкой выхода.
     */
    @Test
    void testHandleInvalidCodeKeepsDialog() {
        String[] invalidCodes = {
                "",
                "   ",
                "не-код",
                UUID.randomUUID().toString()
        };

        for (String invalidCode : invalidCodes) {
            StepTransition transition = handler.handle(
                    new VerifySession(joiningId),
                    invalidCode
            );

            Assertions.assertEquals(CODE_ERROR, transition.response().text());
            Assertions.assertTrue(transition.response().keyboard().isPresent());
            Assertions.assertInstanceOf(
                    VerifySession.class,
                    transition.nextSession().orElseThrow()
            );
        }
    }

    /**
     * Проверяет, что {@code null} вместо кода обрабатывается как неверный код.
     */
    @Test
    void testHandleNullInputKeepsDialog() {
        StepTransition transition = handler.handle(
                new VerifySession(joiningId),
                null
        );

        Assertions.assertEquals(CODE_ERROR, transition.response().text());
        Assertions.assertTrue(transition.response().keyboard().isPresent());
        Assertions.assertTrue(transition.nextSession().isPresent());
    }

    /**
     * Проверяет, что код нельзя использовать для привязки к самому себе.
     */
    @Test
    void testHandleSelfLinkKeepsCodeAndDialog() {
        linkCodeStore.putIfAbsent(code, joiningId);

        StepTransition transition = handler.handle(
                new VerifySession(joiningId),
                code.toString()
        );

        Assertions.assertEquals(SELF_LINK_ERROR, transition.response().text());
        Assertions.assertTrue(transition.response().keyboard().isPresent());
        Assertions.assertTrue(transition.nextSession().isPresent());
        Assertions.assertEquals(joiningId, linkCodeStore.find(code).orElseThrow());
    }

    /**
     * Проверяет, что конфликт платформ не удаляет код
     * и оставляет пользователя в диалоге.
     */
    @Test
    void testHandlePlatformConflictKeepsCodeAndDialog() {
        handler = createHandler(false);
        linkCodeStore.putIfAbsent(code, ownerId);

        StepTransition transition = handler.handle(
                new VerifySession(joiningId),
                code.toString()
        );

        Assertions.assertEquals(CONFLICT_ERROR, transition.response().text());
        Assertions.assertTrue(transition.response().keyboard().isPresent());
        Assertions.assertTrue(transition.nextSession().isPresent());
        Assertions.assertEquals(ownerId, linkCodeStore.find(code).orElseThrow());
    }

    /**
     * Проверяет, что кнопка выхода завершает диалог.
     */
    @Test
    void testHandleExitActionFinishesDialog() {
        StepTransition transition = handler.handle(
                new VerifySession(joiningId),
                VerifyKeyboardFactory.EXIT_MODE_ACTION
        );

        Assertions.assertEquals(EXITED_MESSAGE, transition.response().text());
        Assertions.assertTrue(transition.nextSession().isEmpty());
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-сервис привязки.
     */
    @Test
    void testConstructorRejectsNullLinkService() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new VerifyFsmHandler(null, new VerifyKeyboardFactory())
        );

        Assertions.assertEquals("linkService не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-фабрику клавиатур.
     */
    @Test
    void testConstructorRejectsNullKeyboardFactory() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new VerifyFsmHandler(
                        new LinkService(
                                linkCodeStore,
                                (ownerUserId, joiningUserId) -> true
                        ),
                        null
                )
        );

        Assertions.assertEquals("keyboardFactory не может быть null", exception.getMessage());
    }
}
