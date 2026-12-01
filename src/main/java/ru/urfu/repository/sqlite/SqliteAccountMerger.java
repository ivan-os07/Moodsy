package ru.urfu.repository.sqlite;

import ru.urfu.service.link.AccountMerger;

import java.sql.*;
import java.util.Objects;
import java.util.UUID;

/**
 * Слияние двух пользователей в SQLite:
 * платформы и записи присоединяемого переходят к владельцу кода,
 * присоединяемый удаляется
 */
public class SqliteAccountMerger implements AccountMerger {
    /**
     * База данных
     */
    private final Database database;

    /**
     * Создает сервис слияния пользователей поверх базы данных SQLite
     *
     * @param database база данных SQLite
     * @throws NullPointerException если база данных равна null
     */
    public SqliteAccountMerger(Database database) {
        this.database = Objects.requireNonNull(database, "database не может быть null");
    }

    @Override
    public boolean merge(UUID ownerUserId, UUID joiningUserId) {
        Objects.requireNonNull(joiningUserId, "joiningUserId не может быть null");
        Objects.requireNonNull(ownerUserId, "ownerUserId не может быть null");
        if (ownerUserId.equals(joiningUserId)) {
            throw new IllegalArgumentException("Нельзя слить пользователя с самим собой");

        }

        return database.inTransaction(connection ->
        {
            requireExists(connection, ownerUserId);
            requireExists(connection, joiningUserId);
            if (hasPlatformConflict(connection, ownerUserId, joiningUserId)) {
                return false;
            }

            moveRows(connection, "platform_identities", ownerUserId, joiningUserId);
            moveRows(connection, "mood_entries", ownerUserId, joiningUserId);
            deleteUser(connection, joiningUserId);

            return true;
        });
    }
    /**
     * Проверяет существование пользователя в базе данных.
     *
     * @param connection открытое соединение с базой данных
     * @param userId внутренний UUID пользователя
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     * @throws IllegalArgumentException если пользователь не найден
     */
    private void requireExists(Connection connection, UUID userId) throws SQLException {
        if (!database.userExists(connection, userId)) {
            throw new IllegalArgumentException("Пользователь не найден" + userId);
        }
    }
    /**
     * Конфликт: у обоих пользователей уже есть аккаунт на одной и той же платформе
     */
    private boolean hasPlatformConflict(Connection connection, UUID ownerUserId, UUID joiningUserId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                """
                        SELECT 1
                        FROM platform_identities a
                        JOIN platform_identities b ON a.platform = b.platform
                        WHERE a.user_id = ? AND b.user_id = ?
                        LIMIT 1
                        """
        )) {
            statement.setString(1, ownerUserId.toString());
            statement.setString(2, joiningUserId.toString());
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }
    /**
     * Переносит строки таблицы от присоединяемого пользователя к владельцу
     * Имя таблицы берётся только из констант в этом классе, не от пользователя
     */
    private void moveRows(Connection connection, String tableName, UUID ownerUserId, UUID joiningUserId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE " + tableName + " SET user_id = ? WHERE user_id = ?"
        )) {
            statement.setString(1, ownerUserId.toString());
            statement.setString(2, joiningUserId.toString());
            statement.executeUpdate();
        }

    }

    /**
     * Удаляет пользователя из таблицы users.
     *
     * @param connection открытое соединение с базой данных
     * @param userId внутренний UUID удаляемого пользователя
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
    private void deleteUser(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM users WHERE id = ?"
        )){
            statement.setString(1, userId.toString());
            statement.executeUpdate();
        }
    }
}
