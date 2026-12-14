package ru.urfu.repository.sqlite;

import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;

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
     * Соединение, которе держит бд в памяти живой
     * используется для in-memory базы
     */
    private final Connection keeper;
    /**
     * Признак закрытия бд
     */
    private volatile boolean closed;

    /**
     * Открывает бд в указанном файле, создавая файл,
     * необходимые каталоги и таблицы при необходимости
     *
     * @param file путь к файлу базы данных
     * @throws NullPointerException если file равен null
     * @throws RepositoryException  если не удалось подготовить базу
     */
    public Database(Path file) {
        this(file, false);
    }

    /**
     * Создает изолированную бд в оперативной памяти
     * (для тестов)
     * Данные хранятся до вызова {@link #close()}
     *
     * @throws RepositoryException если не удалось подготовить базу
     */
    public Database() {
        this(null, true);
    }

    /**
     * Создает бд с указанными настройками
     */
    private Database(Path file, boolean inMemory) {
        if (inMemory) {
            url = "jdbc:sqlite:file:moodsy" + UUID.randomUUID()
                    + "?mode=memory&cache=shared";
            properties = baseConfig().toProperties();

        } else {
            Path absolute = Objects.requireNonNull(file, "file не может быть null")
                    .toAbsolutePath();
            try {
                Path parent = absolute.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
            } catch (IOException e) {
                throw new RepositoryException(
                        "Не удалось создать каталог для базы данных: " + file, e
                );
            }
            url = "jdbc:sqlite:" + absolute;
            properties = fileConfig().toProperties();
        }
        try {
            keeper = inMemory
                    ? DriverManager.getConnection(url, properties)
                    : null;

        } catch (SQLException e) {
            throw new RepositoryException(
                    "Не удалось открыть базу данных в памяти", e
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
        if (keeper == null) {
            return;
        }
        try {
            keeper.close();
        } catch (SQLException e) {
            throw new RepositoryException("Не удалось закрыть базу данных", e);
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
    private synchronized Connection openConnection() throws SQLException {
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
     * Создает базовую конфигурацию SQLite
     */
    private SQLiteConfig baseConfig() {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5000);
        /* Транзакция сразу берет блокировку записи,
         поэтому "прочитал - записал" не падает из-за гонки

         */
        config.setTransactionMode(
                SQLiteConfig.TransactionMode.IMMEDIATE
        );
        return config;
    }

    /**
     * Создает конфигурацию файловой бд
     */
    private SQLiteConfig fileConfig() {
        SQLiteConfig config = baseConfig();
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
        config.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
        return config;

    }

    /**
     * Закрывает соединение при ошибке инициализации бд
     */
    private void closeKeeperAfterFailure(RuntimeException exception) {
        if (keeper == null) {
            return;
        }
        try {
            keeper.close();
        } catch (SQLException closeException) {
            //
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