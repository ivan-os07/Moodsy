package ru.urfu.service.link;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Хранилище одноразовых кодов для подключения новой платформы.
 */
public class LinkCodeStore {
    /**
     * Соответствие одноразовых кодов подключения внутренним UUID их владельцев.
     */
    private final Map<UUID, UUID> codeToUser = new ConcurrentHashMap<>();

    /**
     * Сохраняет код привязки, если такой код ещё не зарегистрирован.
     *
     * @param code        одноразовый код привязки
     * @param ownerUserId внутренний идентификатор владельца кода
     * @return {@code true}, если код успешно сохранён; {@code false}, если код уже существует
     * @throws NullPointerException если {@code code} или {@code ownerUserId} равны {@code null}
     */
    public boolean putIfAbsent(UUID code, UUID ownerUserId) {
        Objects.requireNonNull(code);
        Objects.requireNonNull(ownerUserId);

        return codeToUser.putIfAbsent(code, ownerUserId) == null;
    }

    /**
     * Ищет идентификатор владельца по одноразовому коду.
     *
     * @param code одноразовый код привязки
     * @return {@link Optional} с идентификатором владельца или пустой {@link Optional}, если код не найден
     * @throws NullPointerException если {@code code} равен {@code null}
     */
    public Optional<UUID> find(UUID code) {
        Objects.requireNonNull(code);

        return Optional.ofNullable(codeToUser.get(code));
    }

    /**
     * Удаляет одноразовый код из хранилища.
     *
     * @param code одноразовый код привязки
     * @throws NullPointerException если {@code code} равен {@code null}
     */
    public void remove(UUID code) {
        Objects.requireNonNull(code);
        codeToUser.remove(code);
    }
}
