package ru.urfu.service.link;

import java.util.UUID;

/**
 * Контракт операции слияния двух аккаунтов пользователя.
 * Реализацию предоставляет модуль работы с пользователями и БД.
 */
public interface AccountMerger {

    /**
     * Переносит платформы и записи присоединяемого пользователя к владельцу кода
     * и удаляет присоединяемого пользователя.
     *
     * @param ownerUserId   идентификатор главного пользователя (владельца кода)
     * @param joiningUserId идентификатор присоединяемого пользователя
     * @return {@code true}, если слияние прошло успешно;
     *         {@code false}, если обнаружен конфликт платформ
     */
    boolean merge(UUID ownerUserId, UUID joiningUserId);
}