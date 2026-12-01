package ru.urfu.service.link;

import java.util.Optional;
import java.util.UUID;

/**
 * Определяет контракт хранилища одноразовых кодов
 * для подключения дополнительных платформенных аккаунтов
 */
public interface LinkCodeStore {
    /**
     * Сохранение кода по id пользователя
     *
     * @param code        код
     * @param ownerUserId id пользователя
     * @return true, если код сохранён, иначе false
     */
    boolean putIfAbsent(UUID code, UUID ownerUserId);

    /**
     * Поиск пользователя по коду
     *
     * @param code код
     * @return id пользователя, если нашли, иначе пустой Optional
     */
    Optional<UUID> find(UUID code);

    /**
     * Удаляет код подключения из хранилища
     *
     * @param code одноразовый код подключения
     * @return true, если код существовал и был удалён, иначе false
     */
    boolean remove(UUID code);
}
