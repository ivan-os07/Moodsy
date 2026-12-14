package ru.urfu.repository.sqlite;

import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.model.User;
import ru.urfu.repository.UserRepository;
import ru.urfu.service.link.AccountMerger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

/**
 * Хранилище пользователей и их платформ в SQLite
 */
public class SqliteUserRepository implements UserRepository, AccountMerger {
    /**
     * Пользователь по внутреннему UUID вместе со всеми его платформами
     */
    private static final String SELECT_BY_ID ="""
             WITH RECURSIVE
                        ancestors(id) AS (
                            SELECT id
                            FROM users
                            WHERE id = ?
            
                            UNION
            
                            SELECT links.owner_user_id
                            FROM user_links links
                            JOIN ancestors a ON links.linked_user_id = a.id
                        ),
                        root(id) AS (
                            SELECT a.id
                            FROM ancestors a
                            WHERE NOT EXISTS (
                                SELECT 1
                                FROM user_links links
                                WHERE links.linked_user_id = a.id
                            )
                            LIMIT 1
                        ),
                        group_users(id) AS (
                            SELECT id
                            FROM root
            
                            UNION
            
                            SELECT links.linked_user_id
                            FROM user_links links
                            JOIN group_users g ON links.owner_user_id = g.id
                        )
                        SELECT root.id, p.platform, p.platform_user_id
                        FROM root
                        LEFT JOIN group_users g ON 1 = 1
                        LEFT JOIN platform_identities p ON p.user_id = g.id
                        ORDER BY p.rowid
            """;
    private static final String INSERT_USER_SQL = """
            INSERT INTO users (id, created_at)
            VALUES (?, strftime('%Y-%m-%dT%H:%M:%f', 'now', '+3 hours'))""";
    /**
     * Пользователь по одному из его аккаунтов вместе со всеми его платформами
     */
    private static final String SELECT_BY_IDENTITY = """
            WITH RECURSIVE
                        identity_owner(id) AS (
                            SELECT user_id
                            FROM platform_identities
                            WHERE platform = ? AND platform_user_id = ?
                        ),
                        ancestors(id) AS (
                            SELECT id
                            FROM identity_owner
            
                            UNION
            
                            SELECT links.owner_user_id
                            FROM user_links links
                            JOIN ancestors a ON links.linked_user_id = a.id
                        ),
                        root(id) AS (
                            SELECT a.id
                            FROM ancestors a
                            WHERE NOT EXISTS (
                                SELECT 1
                                FROM user_links links
                                WHERE links.linked_user_id = a.id
                            )
                            LIMIT 1
                        ),
                        group_users(id) AS (
                            SELECT id
                            FROM root
            
                            UNION
            
                            SELECT links.linked_user_id
                            FROM user_links links
                            JOIN group_users g ON links.owner_user_id = g.id
                        )
                        SELECT root.id, p.platform, p.platform_user_id
                        FROM root
                        LEFT JOIN group_users g ON 1 = 1
                        LEFT JOIN platform_identities p ON p.user_id = g.id
                        ORDER BY p.rowid""";
    /**
     * Запрос для поиска корневого пользователя группы.
     */
    private final String SELECT_ROOT = """
            WITH RECURSIVE ancestors(id) AS (
                SELECT id
                FROM users
                WHERE id = ?

                UNION

                SELECT links.owner_user_id
                FROM user_links links
                JOIN ancestors a ON links.linked_user_id = a.id
            )
            SELECT a.id
            FROM ancestors a
            WHERE NOT EXISTS (
                SELECT 1
                FROM user_links links
                WHERE links.linked_user_id = a.id
            )
            LIMIT 1
            """;
    /**
     * Запрос для получения платформ, используемых участниками группы.
     */
    private final String SELECT_GROUP_PLATFORMS = """
            WITH RECURSIVE
            ancestors(id) AS (
                SELECT id
                FROM users
                WHERE id = ?
            
                UNION
            
                SELECT links.owner_user_id
                FROM user_links links
                JOIN ancestors a ON links.linked_user_id = a.id
            ),
            root(id) AS (
                SELECT a.id
                FROM ancestors a
                WHERE NOT EXISTS (
                    SELECT 1
                    FROM user_links links
                    WHERE links.linked_user_id = a.id
                )
                LIMIT 1
            ),
            group_users(id) AS (
                SELECT id
                FROM root
            
                UNION
            
                SELECT links.linked_user_id
                FROM user_links links
                JOIN group_users g ON links.owner_user_id = g.id
            )
            SELECT DISTINCT p.platform
            FROM group_users g
            JOIN platform_identities p ON p.user_id = g.id
            """;
    /**
     * Запрос для проверки наличия платформы у любого участника группы.
     */
    private final String SELECT_HAS_PLATFORM = """
            WITH RECURSIVE
            ancestors(id) AS (
                SELECT id
                FROM users
                WHERE id = ?

                UNION

                SELECT links.owner_user_id
                FROM user_links links
                JOIN ancestors a ON links.linked_user_id = a.id
            ),
            root(id) AS (
                SELECT a.id
                FROM ancestors a
                WHERE NOT EXISTS (
                    SELECT 1
                    FROM user_links links
                    WHERE links.linked_user_id = a.id
                )
                LIMIT 1
            ),
            group_users(id) AS (
                SELECT id
                FROM root

                UNION

                SELECT links.linked_user_id
                FROM user_links links
                JOIN group_users g ON links.owner_user_id = g.id
            )
            SELECT 1
            FROM group_users g
            JOIN platform_identities p ON p.user_id = g.id
            WHERE p.platform = ?
            LIMIT 1
            """;
    /**
     * Запрос переноса записей настроения всех участников группы на корень.
     * Параметры: корень группы (откуда строится группа), новый user_id (корень).
     */
    private static final String MOVE_GROUP_MOOD_ENTRIES = """
            WITH RECURSIVE group_users(id) AS (
                SELECT id
                FROM users
                WHERE id = ?

                UNION

                SELECT links.linked_user_id
                FROM user_links links
                JOIN group_users g ON links.owner_user_id = g.id
            )
            UPDATE mood_entries
            SET user_id = ?
            WHERE user_id IN (SELECT id FROM group_users)
            """;
    /**
     * Запрос для создания связи между двумя пользователями.
     */
    private final String INSERT_USER_LINK = """
            INSERT INTO user_links (linked_user_id, owner_user_id)
            VALUES (?, ?)
            """;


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
    /**
     * Проверяет, существует ли пользователь с указанным
     * внутренним идентификатором
     *
     * @param userId     внутренний идентификатор пользователя
     * @return true, если существует
     */
    public boolean userExists(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");

        return database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM users WHERE id = ?"
            )) {
                statement.setString(1, userId.toString());

                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next();
                }
            }
        });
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
    public boolean merge(UUID ownerUserId, UUID joiningUserId) {
        Objects.requireNonNull(ownerUserId, "ownerUserId не может быть null");
        Objects.requireNonNull(joiningUserId, "joiningUserId не может быть null");

        if (ownerUserId.equals(joiningUserId)) {
            throw new IllegalArgumentException(
                    "Нельзя слить пользователя с самим собой"
            );
        }

        return database.inTransaction(connection -> {
            UUID ownerRoot = requireRoot(connection, ownerUserId);
            UUID joiningRoot = requireRoot(connection, joiningUserId);

            if (ownerRoot.equals(joiningRoot)) {
                return false;
            }

            List<PlatformType> ownerPlatforms = getGroupPlatforms(
                    connection,
                    ownerRoot
            );

            for (PlatformType platform : ownerPlatforms) {
                if (hasPlatform(connection, joiningRoot, platform)) {
                    return false;
                }
            }

            insertUserLink(connection, joiningRoot, ownerRoot);
            // Записи читаются по корню группы, поэтому переносим их на него
            moveMoodEntriesToRoot(connection, ownerRoot);

            return true;
        });
    }

    /**
     * Загружает пользователя и все его платформы по внутренниму UUID
     * @param connection открытое соединение с базой
     * @param id внутренний UUID пользователя
     * @return найденный пользователь или пустой список
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
    private Optional<User> loadById(Connection connection,  UUID id) throws SQLException {

        try (PreparedStatement statement = connection.prepareStatement(SELECT_BY_ID)){
            statement.setString(1, id.toString());
            try (ResultSet rs = statement.executeQuery()) {
                return readUser(rs);
            }
        }
    }

    /**
     * Загружает пользователя и все его платформенные идентичности
     * по идентификатору аккаунта одной из подключенных платформ
     * @param connection открытое соединение с бд
     * @param identity платформенная идентичность пользователя
     * @return найденный пользователь или пустой список
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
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
     * Находит корневого пользователя группы по внутреннему UUID.
     *
     * @param connection открытое соединение с базой данных
     * @param userId внутренний UUID пользователя
     * @return UUID корневого пользователя или пустой Optional
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
    private Optional<UUID> findRoot(
            Connection connection,
            UUID userId
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_ROOT
        )) {
            statement.setString(1, userId.toString());

            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(
                            UUID.fromString(resultSet.getString(1))
                    );
                }

                return Optional.empty();
            }
        }
    }
    /**
     * Получает список платформ, используемых участниками группы.
     *
     * @param connection открытое соединение с базой данных
     * @param userId UUID любого участника группы
     * @return список платформ группы
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
    private List<PlatformType> getGroupPlatforms(
            Connection connection,
            UUID userId
    ) throws SQLException {
        List<PlatformType> platforms = new ArrayList<>();

        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_GROUP_PLATFORMS
        )) {
            statement.setString(1, userId.toString());

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    platforms.add(
                            PlatformType.valueOf(resultSet.getString(1))
                    );
                }
            }
        }

        return platforms;
    }
    /**
     * Находит корневого пользователя и выбрасывает исключение,
     * если указанный пользователь не существует.
     *
     * @param connection открытое соединение с базой данных
     * @param userId внутренний UUID пользователя
     * @return UUID корневого пользователя
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
    private UUID requireRoot(
            Connection connection,
            UUID userId
    ) throws SQLException {
        return findRoot(connection, userId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Пользователь не найден: " + userId
                ));
    }
    /**
     * Создает связь между двумя группами пользователей.
     *
     * @param connection открытое соединение с базой данных
     * @param joiningRoot корень присоединяемой группы
     * @param ownerRoot корень группы, к которой выполняется присоединение
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
    private void insertUserLink(
            Connection connection,
            UUID joiningRoot,
            UUID ownerRoot
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                INSERT_USER_LINK
        )) {
            statement.setString(1, joiningRoot.toString());
            statement.setString(2, ownerRoot.toString());
            statement.executeUpdate();
        }
    }

    /**
     * Переносит записи настроения всех участников группы на корневого
     * пользователя, чтобы после слияния история оставалась доступной
     * (записи читаются по UUID корня).
     *
     * @param connection открытое соединение с базой данных
     * @param rootId     UUID корня группы
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
    private void moveMoodEntriesToRoot(Connection connection, UUID rootId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                MOVE_GROUP_MOOD_ENTRIES
        )) {
            statement.setString(1, rootId.toString());
            statement.setString(2, rootId.toString());
            statement.executeUpdate();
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

    /**
     * Находит внутренний UUID пользователя, которому принадлежит
     * платформенная идентичность
     * @param connection открытое соединение с базой данных
     * @param identity платформенная идентичность для поиска
     * @return UUID пользователя или пустой Optional
     * @throws SQLException если ошибка во время SQL-запроса
     */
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

    /**
     * Проверяет, привязан ли к пользователю аккаунт указанной платформы
     * @param connection открытое соединение с базой данных
     * @param userId внутренний UUID пользователя
     * @param platform тип платформы
     * @return true, если у пользователя есть аккаунт указанной платформы
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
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

    /**
     * Сохраняет платформенную идентичность и связывает ее с пользователем
     * @param connection открытое соединение с бд
     * @param userId внутренний идентификатор пользователя
     * @param identity платформенная идентичность
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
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

    /**
     * Создает запись нового пользователя в таблице
     * @param connection открытое соединение с бд
     * @param userId внутренний идентификатор пользователя
     * @throws SQLException если произошла ошибка выполнения SQL-запроса
     */
    private void insertUser(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                INSERT_USER_SQL
        )){
            statement.setString(1, userId.toString());
            statement.executeUpdate();
        }
    }

}