package ru.urfu.repository.inmemory;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.model.User;

import java.util.List;
import java.util.Optional;

/**
 * Тестирование хранилища пользователей в оперативной памяти
 */
class InMemoryUserRepositoryTest {
    /**
     * Репозиторий для тестов
     */
    private InMemoryUserRepository repository;
    /**
     * Тестовый аккаунт telegram
     */
    private final PlatformIdentity telegramIdentity =
            new PlatformIdentity(PlatformType.TELEGRAM, "telegram-123");
    /**
     * Тестовый аккаунт discord
     */
    private final PlatformIdentity discordIdentity =
            new PlatformIdentity(PlatformType.DISCORD, "discord-456");


    /**
     * Создаёт чистый in-memory репозиторий пользователей перед каждым тестом.
     */
    @BeforeEach
    void setUp() {
        repository = new InMemoryUserRepository();
    }

    /**
     * Тестируем поиск пользователя по платформенной идентичности,
     * если пользователь отсутствует
     */
    @Test
    void testFindByPlatformIdentityNoUser() {
        Assertions.assertTrue(repository.findByPlatformIdentity(telegramIdentity)
                .isEmpty());
    }

    /**
     * Тестируем создание пользователя
     * и возвращение существующего
     * пользователя при повторном обращении
     */
    @Test
    void testGetOrCreate() {
        User user = repository.getOrCreate(telegramIdentity);

        Assertions.assertNotNull(user);
        Assertions.assertNotNull(user.getId());
        Assertions.assertEquals(List.of(telegramIdentity), user.getPlatforms());
        Assertions.assertEquals(Optional.of(user), repository
                .findByPlatformIdentity(telegramIdentity));


        User secondUser = repository.getOrCreate(telegramIdentity);
        Assertions.assertEquals(user.getId(), secondUser.getId());
        Assertions.assertEquals(secondUser.getPlatforms(), user.getPlatforms());


        User discordUser = repository.getOrCreate(discordIdentity);
        Assertions.assertNotEquals(user.getId(), discordUser.getId());
    }

    /**
     * Тестируем обработку null в аргументах методов репозитория
     */
    @Test
    void testMethodsRejectNull() {
        NullPointerException findByPlatformException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.findByPlatformIdentity(null)
        );
        Assertions.assertEquals("identity не может быть null",
                findByPlatformException.getMessage());
        NullPointerException getOrCreateException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.getOrCreate(null)
        );
        Assertions.assertEquals("identity не может быть null",
                getOrCreateException.getMessage());
    }

    /**
     * Тестируем невозможность изменения списка платформ
     */
    @Test
    void testGetPlatformsReturnsUnmodifiableList() {
        User user = repository.getOrCreate(telegramIdentity);

        UnsupportedOperationException exception = Assertions.assertThrows(
                UnsupportedOperationException.class,
                () -> user.getPlatforms().add(discordIdentity)
        );
        // Стандартное поведение неизменной коллекции - сообщение null
        Assertions.assertNull(exception.getMessage());
        Assertions.assertEquals(
                List.of(telegramIdentity),
                user.getPlatforms()
        );
    }
}
