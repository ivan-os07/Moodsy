package ru.urfu.service.link;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Реализация хранилища кода для подключения новой платформы
 */
public class InMemoryLinkCodeStore implements LinkCodeStore {
    /**
     * Соответствие одноразовых кодов подключения внутренним UUID их владельцев.
     */
    private final Map<UUID, UUID> codeToUser = new ConcurrentHashMap<>();

    @Override
    public boolean putIfAbsent(UUID code, UUID ownerUserId) {
        Objects.requireNonNull(code);
        Objects.requireNonNull(ownerUserId);

        return codeToUser.putIfAbsent(code, ownerUserId) == null;
    }

    @Override
    public Optional<UUID> find(UUID code) {
        Objects.requireNonNull(code);

        return Optional.ofNullable(codeToUser.get(code));
    }

    @Override
    public boolean remove(UUID code) {
        Objects.requireNonNull(code);
        return codeToUser.remove(code) != null;
    }
}
