package ru.urfu.service.fsm;

import ru.urfu.application.BotResponse;

import java.util.UUID;

/**
 * Единый контракт для состояния (шага) диалога
 * Вход в сценарий и продолжение диалога обрабатываются одинаково: через {@link #handle(UUID, String)}.
 * <p>
 * Состояние хранит только данные, собранные к этому шагу, само проверяет ввод,
 * само выбирает следующий шаг и само сохраняет его в {@link SessionStore}
 * (или удаляет сессию при завершении сценария).
 */
public interface DialogState {
    /**
     * Обрабатывает ввод пользователя на текущем шаге
     *
     * @param userId идентификатор пользователя
     * @param input  текст сообщения или значение нажатой кнопки
     * @return ответ пользователю
     * @throws NullPointerException если {@code userId} или {@code input} равны {@code null}
     */
    BotResponse handle(UUID userId, String input);
}
