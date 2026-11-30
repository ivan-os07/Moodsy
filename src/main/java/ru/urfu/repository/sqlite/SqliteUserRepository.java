package ru.urfu.repository.sqlite;

import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.model.User;
import ru.urfu.repository.UserRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

/**
 * Хранилище пользователей и их платформ в SQLite
 */
public class SqliteUserRepository implements UserRepository {
    /**
     * Пользователь по внутреннему UUID вместе со всеми его платформами
     */
    private static final String SELECT_BY_ID = """
            SELECT u.id, p.platform, p.platform_user_id
            FROM users u
            LEFT JOIN platform_identities p ON p.user_id = u.id
            WHERE u.id = ?
            ORDER BY p.rowid""";
    /**
     * Пользователь по одному из его аккаунтов вместе со всеми его платформами
     */
    private static final String SELECT_BY_IDENTITY = """
            SELECT p2.user_id, p2.platform, p2.platform_user_id
            FROM platform_identities p1
            JOIN platform_identities p2 ON p2.user_id = p1.user_id
            WHERE p1.platform = ? AND p1.platform_user_id = ?
            ORDER BY p2.rowid""";
    /**
     * База данных
     */
    private final Database database;

    /**
     * Создает репозиторий поверх базы данных
     */
    public SqliteUserRepository(Database database) {
        this.database = Objects.requireNonNull(database, "database не может быть null");
    }

    @Override
    public Optional<User> findById(UUID id) {
        Objects.requireNonNull(id, "id не может быть null");
        return database.read(connection -> loadById(connection, id));
    }

    @Override
    public Optional<User> findByPlatformIdentity(PlatformIdentity identity) {
        Objects.requireNonNull(identity, "identity не может быть null");
        return database.read(connection -> loadByIdentity(connection, identity));
    }

    @Override
    public User getOrCreate(PlatformIdentity identity) {
        Objects.requireNonNull(identity, "identity не может быть null");
        //Пользователь уже есть
        Optional<User> exsisting = findByPlatformIdentity(identity);
        if (exsisting.isPresent()) {
            return exsisting.get();
        }
        return database.inTransaction(connection -> {
            Optional<User> concurrent = loadByIdentity(connection, identity);
            if (concurrent.isPresent()) {
                return concurrent.get();
            }
            UUID newId = UUID.randomUUID();
            insertUser(connection, newId);
            insertIdentity(connection, newId, identity);
            return new User(newId, List.of(identity));
        });
    }

    @Override
    public User addPlatformIdentity(UUID userId, PlatformIdentity identity) {
        Objects.requireNonNull(identity, "identity не может быть null");
        Objects.requireNonNull(userId, "userId не может быть null");

        return database.inTransaction(connection -> {
            if (!database.userExists(connection, userId)) {
                throw new IllegalArgumentException(
                        "Пользователь не найден" + userId
                );

            }
            Optional<UUID> owner = findOwner(connection, identity);
            if (owner.isPresent() && !owner.get().equals(userId)) {
                throw new IllegalStateException(
                        "Аккаунт платформы уже привязан к другому пользователю"
                );
            }
            // Если owner == userId - ничего не делаем, аккаунт уже привязан
            if (owner.isEmpty()) {
                if (hasPlatform(connection, userId, identity.platform())) {
                    throw new IllegalStateException(
                            "У пользователя уже привязан аккаунт на платформе" + identity.platform()
                    );
                }
                insertIdentity(connection, userId, identity);
            }
            return loadById(connection, userId).orElseThrow(() ->
                    new IllegalStateException("Пользователь пропал во время операции: " + userId));

        });


    }
    private Optional<User> loadById(Connection connection,  UUID id) throws SQLException {

        try (PreparedStatement statement = connection.prepareStatement(SELECT_BY_ID)){
            statement.setString(1, id.toString());
            try (ResultSet rs = statement.executeQuery()) {
                return readUser(rs);
            }
        }
    }
    private Optional<User> loadByIdentity(Connection connection, PlatformIdentity identity) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_BY_IDENTITY)) {
            statement.setString(1, identity.platform().name());
            statement.setString(2, identity.platformUserId());
            try (ResultSet rs = statement.executeQuery()) {
                return readUser(rs);
            }
        }
    }
    /**
     * Собирает пользователя из строк вида: (id пользователя, платформа, id на платформе)
     * У пользователя без платформ платформа в строке равна null
     */
    private Optional<User> readUser(ResultSet resultSet) throws SQLException {
        UUID userId = null;
        List<PlatformIdentity> identities = new ArrayList<>();
        while (resultSet.next()) {
            userId = UUID.fromString(resultSet.getString(1));
            String platform = resultSet.getString(2);
            if (platform != null) {
                identities.add(new PlatformIdentity(
                        PlatformType.valueOf(platform),
                        resultSet.getString(3)
                        )
                );
            }
        }

        return userId == null
                ? Optional.empty()
                : Optional.of(new User(userId, identities));
    }
    private Optional<UUID> findOwner(Connection connection, PlatformIdentity identity) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT user_id FROM platform_identities "
                + "WHERE platform = ? AND platform_user_id = ?"
        )) {
            statement.setString(1, identity.platform().name());
            statement.setString(2, identity.platformUserId());
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next()
                        ? Optional.of(UUID.fromString(rs.getString(1)))
                        : Optional.empty();
            }
        }
    }
    private boolean hasPlatform(Connection connection, UUID userId, PlatformType platform) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM platform_identities WHERE user_id = ? AND platform = ?"
        )){
            statement.setString(1, userId.toString());
            statement.setString(2, platform.name());
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }
    private void insertIdentity(Connection connection, UUID userId, PlatformIdentity identity) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO platform_identities (platform, platform_user_id, user_id) VALUES (?, ?, ?)"
        )){
            statement.setString(1, identity.platform().name());
            statement.setString(2, identity.platformUserId());
            statement.setString(3, userId.toString());
            statement.executeUpdate();
            }
    }
    private void insertUser(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO users (id) VALUES (?)"
        )){
            statement.setString(1, userId.toString());
            statement.executeUpdate();
        }
    }

}
