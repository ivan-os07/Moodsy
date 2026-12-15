package ru.urfu.service.fsm;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;

import java.util.UUID;

/**
 * Тестирование in-memory хранилища состояний диалогов.
 */
class InMemorySessionStoreTest {

    /**
     * Хранилище состояний, создаваемое перед каждым тестом.
     */
    private SessionStore store;

    /**
     * Идентификатор первого пользователя.
     */
    private final UUID firstUserId = UUID.randomUUID();

    /**
     * Идентификатор второго пользователя.
     */
    private final UUID secondUserId = UUID.randomUUID();

    /**
     * Создаёт пустое хранилище перед каждым тестом.
     */
    @BeforeEach
    void setUp() {
        store = new InMemorySessionStore();
    }

    /**
     * Проверяет, что сохранённое состояние возвращается тому же пользователю.
     */
    @Test
    void testSaveAndFindById() {
        DialogState state = (_, _) -> new BotResponse("ok");

        store.save(firstUserId, state);

        Assertions.assertSame(
                state,
                store.findById(firstUserId).orElseThrow()
        );
    }

    /**
     * Проверяет, что для пользователя без открытого диалога возвращается пустой Optional.
     */
    @Test
    void testFindByIdUnknownUser() {
        Assertions.assertTrue(store.findById(firstUserId).isEmpty());
    }

    /**
     * Проверяет, что повторное сохранение заменяет предыдущее состояние пользователя.
     */
    @Test
    void testSaveReplacesExistingSession() {
        DialogState first = (_, _) -> new BotResponse("first");
        DialogState second = (_, _) -> new BotResponse("second");

        store.save(firstUserId, first);
        store.save(firstUserId, second);

        Assertions.assertSame(
                second,
                store.findById(firstUserId).orElseThrow()
        );
    }

    /**
     * Проверяет, что удаление возвращает удалённое состояние и убирает его из хранилища.
     */
    @Test
    void testRemoveExistingSession() {
        DialogState state = (_, _) -> new BotResponse("ok");
        store.save(firstUserId, state);

        DialogState removed = store.remove(firstUserId).orElseThrow();

        Assertions.assertSame(state, removed);
        Assertions.assertTrue(store.findById(firstUserId).isEmpty());
        Assertions.assertFalse(store.hasSession(firstUserId));
    }

    /**
     * Проверяет, что удаление несуществующего диалога ничего не возвращает.
     */
    @Test
    void testRemoveUnknownUser() {
        Assertions.assertTrue(store.remove(firstUserId).isEmpty());
    }

    /**
     * Проверяет, что состояния разных пользователей хранятся раздельно:
     * удаление одного диалога не затрагивает другой.
     */
    @Test
    void testSessionsOfDifferentUsersAreIsolated() {
        DialogState firstState = (_, _) -> new BotResponse("first");
        DialogState secondState = (_, _) -> new BotResponse("second");
        store.save(firstUserId, firstState);
        store.save(secondUserId, secondState);

        Assertions.assertSame(
                firstState,
                store.findById(firstUserId).orElseThrow()
        );
        Assertions.assertSame(
                secondState,
                store.findById(secondUserId).orElseThrow()
        );

        store.remove(firstUserId);

        Assertions.assertTrue(store.findById(firstUserId).isEmpty());
        Assertions.assertSame(
                secondState,
                store.findById(secondUserId).orElseThrow()
        );
    }

    /**
     * Проверяет, что сохранение с {@code null}-идентификатором пользователя
     * вызывает {@link NullPointerException}.
     */
    @Test
    void testSaveRejectsNullUserId() {
        DialogState state = (_, _) -> new BotResponse("ok");

        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class, () -> store.save(null, state)
        );

        Assertions.assertEquals(
                "userId не может быть null",
                exception.getMessage()
        );
    }

    /**
     * Проверяет, что сохранение {@code null}-состояния вызывает {@link NullPointerException}.
     */
    @Test
    void testSaveRejectsNullState() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class, () -> store.save(firstUserId, null)
        );

        Assertions.assertEquals(
                "state не может быть null",
                exception.getMessage()
        );
    }

    /**
     * Проверяет, что поиск по {@code null}-идентификатору вызывает {@link NullPointerException}.
     */
    @Test
    void testFindByIdRejectsNullUserId() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class, () -> store.findById(null)
        );

        Assertions.assertEquals(
                "userId не может быть null",
                exception.getMessage()
        );
    }

    /**
     * Проверяет, что удаление по {@code null}-идентификатору вызывает {@link NullPointerException}.
     */
    @Test
    void testRemoveRejectsNullUserId() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class, () -> store.remove(null)
        );

        Assertions.assertEquals(
                "userId не может быть null",
                exception.getMessage()
        );
    }

    /**
     * Проверяет, что проверка наличия сессии по {@code null}-идентификатору вызывает {@link NullPointerException}.
     */
    @Test
    void testHasSessionRejectsNullUserId() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class, () -> store.hasSession(null)
        );

        Assertions.assertEquals(
                "userId не может быть null",
                exception.getMessage()
        );
    }

    /**
     * Проверяет, что {@code hasSession} возвращает {@code true} для пользователя
     * с открытым диалогом и {@code false} для пользователя без него.
     */
    @Test
    void testHasSession() {
        DialogState firstState = (_, _) -> new BotResponse("first");

        store.save(firstUserId, firstState);

        Assertions.assertTrue(store.hasSession(firstUserId));
        Assertions.assertFalse(store.hasSession(secondUserId));
    }
}
