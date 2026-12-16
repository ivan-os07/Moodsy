package ru.urfu.repository.sqlite;

import ru.urfu.model.MoodEntry;
import ru.urfu.model.Sphere;
import ru.urfu.repository.MoodRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Реализация репозитория с записями настроения в SQLite
 * Обеспечивает сохранение и получение записей
 */
public class SqliteMoodRepository implements MoodRepository {
    /**
     * Формат даты в базе
     */
    private final DateTimeFormatter timestamp =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSSSSS");
    /**
     * Общая часть запросов выборки: записи всех участников группы,
     * корнем которой является указанный пользователь
     */
    private final String selectColumns =
            "SELECT m.created_at, m.score, m.sphere, m.note "
                    + "FROM mood_entries m "
                    + "JOIN user_groups g ON g.member_id = m.user_id "
                    + "WHERE g.root_id = ? ";
    /**
     * База данных
     */
    private final Database database;

    /**
     * Создает репозиторий поверх бд
     *
     * @param database база данных
     */
    public SqliteMoodRepository(Database database) {
        this.database = Objects.requireNonNull(database, "database не может быть null");
    }

    @Override
    public void save(UUID userId, MoodEntry entry) {
        Objects.requireNonNull(userId, "userId не может null");
        Objects.requireNonNull(entry, "entry не может null");

        database.inTransaction(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO mood_entries "
                            + "(user_id, created_at, score, sphere, note) "
                            + "VALUES (?, ?, ?, ?, ?)"
            )) {
                statement.setString(1, userId.toString());
                statement.setString(2, entry.createdAt().format(timestamp));
                statement.setInt(3, entry.score());
                statement.setString(4, entry.sphere().name());
                statement.setString(5, entry.note());
                statement.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public List<MoodEntry> findLast(UUID userId, int limit) {
        Objects.requireNonNull(userId, "userId не может null");
        if (limit <= 0) return List.of();

        return database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    selectColumns + "ORDER BY m.created_at DESC, m.id DESC LIMIT ?"
            )) {
                statement.setString(1, userId.toString());
                statement.setInt(2, limit);
                try (ResultSet rs = statement.executeQuery()) {
                    return readEntries(rs);
                }
            }
        });
    }

    @Override
    public List<MoodEntry> findByPeriod(UUID userId, LocalDateTime from, LocalDateTime to) {
        Objects.requireNonNull(userId, "userId не может null");
        Objects.requireNonNull(from, "from не может null");
        Objects.requireNonNull(to, "to не может null");

        if (!from.isBefore(to)){
            throw new IllegalArgumentException("Начало периода должно быть раньше конца");
        }
        return database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    selectColumns
                            + "AND m.created_at >= ? AND m.created_at < ? "
                            + "ORDER BY m.created_at, m.id")) {
                statement.setString(1, userId.toString());
                statement.setString(2, from.format(timestamp));
                statement.setString(3, to.format(timestamp));
                try (ResultSet rs = statement.executeQuery()) {
                    return readEntries(rs);
                }

            }
        });
    }

    /**
     * Преобразует результат SQL запроса в список записей настроения
     * @param rs результат выполнения SQL-запроса
     * @return неизменяемый список записей настроения
     * @throws SQLException если произошла ошибка чтения результата запроса
     */
    private List<MoodEntry> readEntries(ResultSet rs) throws SQLException {
        List<MoodEntry> entries = new ArrayList<>();
        while (rs.next()) {
            entries.add(new MoodEntry(
                    LocalDateTime.parse(rs.getString(1), timestamp),
                    rs.getInt(2),
                    Sphere.valueOf(rs.getString(3)),
                    rs.getString(4)
            ));
        }
        return List.copyOf(entries);
    }
}