package ru.urfu.repository.sqlite;

/**
 * Непроверяемое исключение для ошибок доступа к бд
 */
public class RepositoryException extends RuntimeException {
    /**
     * Создает исключение с сообщением и причиной
     *
     * @param message описание ошибки
     * @param cause   исходное исключение
     */
    public RepositoryException(String message, Throwable cause) {
        super(message, cause);
    }
}
