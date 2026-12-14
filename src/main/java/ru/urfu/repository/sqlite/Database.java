package ru.urfu.repository.sqlite;

import ru.urfu.config.DatabaseConfig;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

/**
 * Управляет доступом к SQLite бд:
 * открывает соединения, создает схему,
 * выполняет операции на чтение и транзакции
 * (Соединение открывается на каждую операцию,
 * для SQLite это дешево)
 */
public class Database implements AutoCloseable {

    /**
     * Запросы создания схемы
     */
    private final List<String> CREATE_SCHEMA_QUERIES = List.of(
            """
                        CREATE TABLE IF NOT EXISTS users (
                        id TEXT PRIMARY KEY,
                        created_at TEXT NOT NULL
                        )
                    """,
            """
                    CREATE TABLE IF NOT EXISTS user_links (
                        linked_user_id TEXT PRIMARY KEY
                            REFERENCES users(id) ON DELETE CASCADE,
                        owner_user_id TEXT NOT NULL
                            REFERENCES users(id) ON DELETE CASCADE,
                        CHECK (linked_user_id != owner_user_id)
                    )
                    """,
            """
                    CREATE INDEX IF NOT EXISTS idx_user_links_owner
                    ON user_links (owner_user_id)
                    """,
            """
                    CREATE VIEW IF NOT EXISTS user_groups AS
                    WITH RECURSIVE tree(member_id, root_id) AS (
                        SELECT u.id, u.id
                        FROM users u
                        WHERE NOT EXISTS (
                            SELECT 1 FROM user_links l
                            WHERE l.linked_user_id = u.id
                        )
                        UNION ALL
                        SELECT l.linked_user_id, t.root_id
                        FROM user_links l
                        JOIN tree t ON l.owner_user_id = t.member_id
                    )
                    SELECT member_id, root_id FROM tree
                    """, """
                    CREATE TABLE IF NOT EXISTS platform_identities (
                        platform TEXT NOT NULL,
                        platform_user_id TEXT NOT NULL,
                        user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                        PRIMARY KEY (platform, platform_user_id),
                        UNIQUE (user_id, platform)
                    )
                    """,
            """
                    CREATE TABLE IF NOT EXISTS mood_entries (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                        created_at TEXT NOT NULL,
                        score INTEGER NOT NULL CHECK (score BETWEEN 1 AND 10),
                        sphere TEXT NOT NULL CHECK (
                            sphere IN ('WORK', 'SOCIAL', 'HEALTH', 'REST')
                        ),
                        note TEXT NOT NULL DEFAULT ''
                    )
                    """, """
                    CREATE INDEX IF NOT EXISTS idx_mood_entries_user_created
                    ON mood_entries (user_id, created_at, id)
                    """
    );
    /**
     * JDBC-адрес бд
     */
    private final String url;
    /**
     * Настройки соединения
     */
    private final Properties properties;
    /**
     * Соединение, поддерживающее жизненный цикл базы данных
     */
    private final Connection keeper;
    /**
     * Признак закрытия бд
     */
    private volatile boolean closed;

    /**
     * Создает базу данных на основании конфигурации приложения.
     *
     * @throws RepositoryException если не удалось подготовить базу
     */
    public Database() {
        DatabaseConfig config = new DatabaseConfig();

        url = config.getUrl();
        properties = config.getSQLiteConfig().toProperties();

        try {
            keeper = DriverManager.getConnection(url, properties);
        } catch (SQLException e) {
            throw new RepositoryException(
                    "Не удалось открыть базу данных", e
            );
        }

        try {
            initSchema();
        } catch (RuntimeException e) {
            closeKeeperAfterFailure(e);
            throw e;
        }
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }

        closed = true;

        try {
            keeper.close();
        } catch (SQLException e) {
            throw new RepositoryException(
                    "Не удалось закрыть базу данных", e
            );
        }
    }
    /**
     * Закрывает соединение при ошибке инициализации базы данных.
     *
     * @param exception исходное исключение
     */
    private void closeKeeperAfterFailure(RuntimeException exception) {
        try {
            keeper.close();
        } catch (SQLException closeException) {
            exception.addSuppressed(closeException);
        }
    }

    /**
     * Выполняет операцию чтения на отдельном соединении
     *
     * @param work выполняемая операция
     * @param <T>  тип результата
     * @return результат операции
     * @throws NullPointerException если work равен null
     * @throws RepositoryException  при ошибке SQL
     *
     */
    public <T> T read(SqlWork<T> work) {
        Objects.requireNonNull(work, "work не может быть null");
        try (Connection connection = openConnection()) {
            return work.apply(connection);
        } catch (SQLException e) {
            throw new RepositoryException("Ошибка чтения базы данных", e);
        }
    }
    /**
     * Выполняет операцию в транзакции: при исключении все изменения откатываются
     * Непроверяемые исключения из операции пробрасываются без изменений
     *
     * @param work операция
     * @param <T>  тип результата
     * @return результат операции
     * @throws RepositoryException при ошибке SQL
     */
    public <T> T inTransaction(SqlWork<T> work) {
        Objects.requireNonNull(work, "work не может быть null");
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.apply(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        } catch (SQLException e) {
            throw new RepositoryException("Ошибка записи в базу данных", e);
        }
    }

    /**
     * Открывает новое соединение с бд
     *
     * @return открытое соединение
     * @throws SQLException          если не удалось открыть соединение
     * @throws IllegalStateException если бд уже закрыта
     */
    private Connection openConnection() throws SQLException {
        if (closed) {
            throw new IllegalStateException("База данных уже закрыта");
        }
        return DriverManager.getConnection(url, properties);
    }

    /**
     * Создает таблицы и индексы бд
     *
     * @throws RepositoryException если не удалось создать схему
     */
    private void initSchema() {
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            for (String sql : CREATE_SCHEMA_QUERIES) {
                statement.execute(sql);
            }
        } catch (SQLException e) {
            throw new RepositoryException("Не удалось создать схему базы данных", e);
        }
    }



    /**
     * Пытается откатить транзакцию, не заменяя исходное исключение
     */
    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // исходная ошибка важнее ошибки отката
        }
    }
}