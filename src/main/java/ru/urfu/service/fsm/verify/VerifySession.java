package ru.urfu.service.fsm.verify;

import ru.urfu.service.fsm.UserSession;

import java.util.Objects;
import java.util.UUID;

/**
 * Состояние диалога добавления новой платформы.
 *
 * @param userId внутренний идентификатор пользователя
 */
public record VerifySession(UUID userId) implements UserSession {

    public VerifySession {
        Objects.requireNonNull(userId, "userId не может быть null");
    }
}