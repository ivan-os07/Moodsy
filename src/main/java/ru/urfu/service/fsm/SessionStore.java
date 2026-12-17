package ru.urfu.service.fsm;

import java.util.Optional;
import java.util.UUID;

/**
 * Контракт хранилища активных состояний диалогов всех пользователей.
 * Позволяет нескольким пользователям проходить сценарии FSM одновременно.
 * Состояния не сохраняются между перезапусками бота.
 */
public interface SessionStore {
    /**
     * Сохраняет текущее состояние пользователя, заменяя предыдущее.
     *
     * @param userId идентификатор пользователя
     * @param state  новое текущее состояние диалога
     * @throws NullPointerException если {@code userId} или {@code state} равны {@code null}
     */
    void save(UUID userId, DialogState state);

    /**
     * Возвращает текущее состояние диалога пользователя.
     *
     * @param userId идентификатор пользователя
     * @return состояние пользователя или пустой {@link Optional}, если диалог не запущен
     * @throws NullPointerException если {@code userId} равен {@code null}
     */
    Optional<DialogState> findById(UUID userId);

    /**
     * Удаляет текущее состояние диалога пользователя.
     *
     * @param userId идентификатор пользователя
     * @return удалённое состояние или пустой {@link Optional}, если удалять было нечего
     * @throws NullPointerException если {@code userId} равен {@code null}
     */
    Optional<DialogState> remove(UUID userId);

    /**
     * Проверяет, есть ли у пользователя активный диалог.
     *
     * @param userId идентификатор пользователя
     * @return {@code true}, если состояние существует, иначе {@code false}
     * @throws NullPointerException если {@code userId} равен {@code null}
     */
    boolean hasSession(UUID userId);
}