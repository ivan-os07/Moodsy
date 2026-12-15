package ru.urfu.service.fsm;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Хранилище состояний диалогов в оперативной памяти.
 * Потокобезопасная коллекция позволяет вести диалоги разных пользователей параллельно.
 */
public class InMemorySessionStore implements SessionStore {
    /**
     * Текущие состояния диалогов, разделённые по идентификаторам пользователей.
     */
    private final ConcurrentHashMap<UUID, DialogState> states = new ConcurrentHashMap<>();

    @Override
    public void save(UUID userId, DialogState state) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(state, "state не может быть null");
        states.put(userId, state);
    }

    @Override
    public Optional<DialogState> findById(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");
        return Optional.ofNullable(states.get(userId));
    }

    @Override
    public Optional<DialogState> remove(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");
        return Optional.ofNullable(states.remove(userId));
    }

    @Override
    public boolean hasSession(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");
        return states.containsKey(userId);
    }
}