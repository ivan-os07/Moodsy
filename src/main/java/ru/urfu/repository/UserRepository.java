package ru.urfu.repository;

import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.User;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/**
 * Контракт хранения пользователей и списка их привязанных платформ
 */
public interface UserRepository {


    /**
     * Ищет пользователя по идентификатору аккаунта с платформы
     *
     * @param identity идентификатор пользователя с внешней платформы
     * @return Optional с найденным пользователем или пустой Optional
     * @throws NullPointerException если identity равен null
     */
    Optional<User> findByPlatformIdentity(PlatformIdentity identity);

    /**
     * Возвращает пользователя по идентификатору аккаунта платформы
     * если такого нет, создает нового пользователя бота
     *
     * @param identity идентификатор пользователя с внешней платформы
     * @return существующий или созданный пользователь
     * @throws NullPointerException если identity равен null
     */
    User getOrCreate(PlatformIdentity identity);



}
