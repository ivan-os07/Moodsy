package ru.urfu.repository.sqlite;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Операция, выполняемая на открытом соединении с бд
 * @param <T> тип результата операции
 */
@FunctionalInterface
public interface SqlWork<T> {
    /**
     * Выполняет операцию
     * @param connection открытое соединение
     * @return результат операции
     * @throws SQLException при ошибке SQL
     */
    T apply(Connection connection) throws SQLException;
}
