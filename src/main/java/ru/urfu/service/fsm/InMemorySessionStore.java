package ru.urfu.service.fsm;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


/**
 * Хранилище сессий в оперативной памяти.
 * Потокобезопасная коллекция позволяет вести диалоги разных пользователей параллельно.
 */
public class InMemorySessionStore implements SessionStore{
    /**
     * Открытые сессии диалогов, разделённые по идентификаторам пользователей.
     */
    private final ConcurrentHashMap<UUID, UserSession> sessions = new ConcurrentHashMap<>();


    @Override
    public void save(UserSession session) {
        Objects.requireNonNull(session, "session не может быть null");
        sessions.put(session.userId(), session);
    }


    @Override
    public Optional<DialogState> findById(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");
        //TODO
    }

    @Override
    public Optional<DialogState> remove(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");
        //TODO
    }

    @Override
    public boolean hasSession(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");
        return sessions.containsKey(userId);
    }
}
