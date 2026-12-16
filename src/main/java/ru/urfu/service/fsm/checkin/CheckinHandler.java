package ru.urfu.service.fsm.checkin;

import ru.urfu.application.BotResponse;
import ru.urfu.model.MoodEntry;
import ru.urfu.model.Sphere;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.fsm.SessionStore;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Управляет пошаговым диалогом чекина (управляет сессией):
 * <ul>
 *     <li>Проверяет ввод</li>
 *     <li>Переводит пользователя между шагами</li>
 *     <li>Сохраняет готовую запись в репозиторий</li>
 * </ul>
 */
public class CheckinHandler {

    /**
     * Команда возврата на предыдущий шаг.
     */
    private final String CMD_BACK = "/back";

    /**
     * Команда пропуска заметки.
     */
    private final String CMD_SKIP = "/skip";

    /**
     * Команда сохранения записи.
     */
    private final String CMD_APPROVE = "/approve";

    /**
     * Команда отмены записи.
     */
    private final String CMD_REJECT = "/reject";

    /**
     * Минимально допустимая оценка настроения.
     */
    private final int MIN_SCORE = 1;

    /**
     * Максимально допустимая оценка настроения.
     */
    private final int MAX_SCORE = 10;

    /**
     * Приглашение ввести оценку.
     */
    private final String SCORE_PROMPT = "Введите оценку от 1 до 10";

    /**
     * Приглашение ввести заметку.
     */
    private final String NOTE_PROMPT = "Добавьте заметку или отправьте /skip";

    /**
     * Сообщение о выборе сферы
     */
    private final String SPHERE_PROMPT = """
            Выберите сферу из предложенных:
            Дела, Общение, Здоровье, Отдых
            """;

    /**
     * Сообщение об ошибке оценки.
     */
    private final String SCORE_ERROR = "❌ Ошибка: оценка настроения должна быть числом от 1 до 10.";

    /**
     * Сообщение о неизвестной команде на шаге заметки.
     */
    private final String UNKNOWN_COMMAND = "❌ Неизвестная команда. Доступны: /skip, /back, /exit";

    /**
     * Сообщение об ошибке при вызове команды /skip не на шаге заметки.
     */
    private final String SKIP_ERROR = "❌ Ошибка: команда /skip доступна только при вводе заметки.";


    /**
     * Сообщение о невозможности вернуться назад с первого шага.
     */
    private final String FIRST_STEP = "❌ Вы на первом шаге, вернуться назад нельзя.";

    /**
     * Подсказка о доступных действиях на шаге предпросмотра.
     */
    private final String PREVIEW_HINT = "Пожалуйста, подтвердите запись с помощью /approve или отмените через /reject.";

    /**
     * Сообщение об успешном сохранении записи.
     */
    private final String SAVED = "✅ Запись сохранена.";

    /**
     * Сообщение о завершении диалога без сохранения.
     */
    private final String EXITED = "Сессия завершена без сохранения отметки";

    /**
     * Сообщение об ошибке при выборе сферы
     */
    private final String SPHERE_ERROR = "❌Ошибка: НЕОБХОДИМО выбрать только из предложенных сфер.";

    /**
     * Репозиторий записей настроения.
     */
    private final MoodRepository moodRepository;

    /**
     * Источник времени, приведённый к московскому (UTC+3).
     */
    private final Clock clock;

    /**
     * Фабрика клавиатур для шагов чекина.
     */
    private final CheckinKeyboardFactory keyboardFactory;

    /**
     * Хранилище открытых диалоговых сессий.
     */
    private final SessionStore sessionStore;

    /**
     * Создаёт сервис диалога чекина.
     *
     * @param moodRepository  репозиторий записей настроения
     * @param clock           источник времени; время приводится к московскому (UTC+3)
     * @param keyboardFactory фабрика клавиатур для шагов чекина
     * @param sessionStore    хранилище открытых диалоговых сессий
     */
    public CheckinHandler(
            MoodRepository moodRepository,
            Clock clock,
            CheckinKeyboardFactory keyboardFactory,
            SessionStore sessionStore
    ) {
        this.moodRepository = Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        this.clock = Objects.requireNonNull(clock, "clock не может быть null").withZone(ZoneOffset.ofHours(3));
        this.keyboardFactory = Objects.requireNonNull(keyboardFactory, "keyboardFactory не может быть null");
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
    }

    /**
     * Запускает новый диалог чекина, сохраняет начальную сессию и возвращает первый шаг.
     *
     * @param userId идентификатор пользователя
     * @return ответ первого шага диалога
     * @throws NullPointerException если {@code userId} равен {@code null}
     */
    public BotResponse start(UUID userId) {
        return continueStep(SCORE_PROMPT, new CheckinSession(userId));
    }

    /**
     * Обрабатывает ввод пользователя в рамках его текущей сессии чекина.
     *
     * @param session текущая сессия диалога чекина
     * @param text    текст сообщения или значение нажатой кнопки
     * @return ответ на текущий шаг диалога
     * @throws NullPointerException если {@code session} равна {@code null}
     */
    public BotResponse handle(CheckinSession session, String text) {
        Objects.requireNonNull(session, "session не может быть null");

        String input = text == null ? "" : text.trim();
        String command = input.toLowerCase(Locale.ROOT);

        return switch (command) {
            case CMD_BACK -> handleBack(session);
            case CMD_SKIP -> handleSkip(session);
            default -> switch (session.step()) {
                case SCORE -> handleScore(session, input);
                case SPHERE -> handleSphere(session, input);
                case NOTE -> handleNote(session, input);
                case PREVIEW -> handlePreview(session, command);
            };
        };
    }


    /**
     * На шаге PREVIEW: /approve сохраняет запись, /reject отменяет диалог,
     * остальной ввод повторяет подсказку.
     *
     * @param session текущая сессия
     * @param command ввод пользователя в нижнем регистре
     * @return сообщение по результату
     */
    private BotResponse handlePreview(CheckinSession session, String command) {
        if (CMD_APPROVE.equals(command)) {
            return handleApprove(session);
        }
        if (CMD_REJECT.equals(command)) {
            return finishStep(session.userId(), EXITED);
        }
        return continueStep(PREVIEW_HINT, session);
    }

    /**
     * Принимает оценку на шаге SCORE и переводит диалог на шаг SPHERE.
     *
     * @param session текущая сессия
     * @param text    введённый текст
     * @return приглашение ввести сферу или сообщение об ошибке
     */
    private BotResponse handleScore(CheckinSession session, String text) {
        // тк мы приняли сессию, то она точно не пуста (мы проверили ее в handle)
        int score;
        try {
            score = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            // Сессия остается та же самая(с теми же данными)
            return continueStep(SCORE_ERROR, session);
        }

        // валидация
        if (score < MIN_SCORE || score > MAX_SCORE) {
            // Сессия остается та же самая(с теми же данными)
            return continueStep(SCORE_ERROR, session);
        }

        return continueStep(
                SPHERE_PROMPT,
                session.withScore(score, CheckinStep.SPHERE)
        );
    }

    /**
     * Принимает название сферы на шаге SPHERE и переводит диалог на шаг NOTE.
     *
     * @param session текущая сессия
     * @param text    введённый текст
     * @return приглашение ввести заметку или сообщение об ошибке
     */
    private BotResponse handleSphere(CheckinSession session, String text) {
        // тк мы приняли сессию, то она точно не пуста (мы проверили ее в handle)
        if (text.startsWith("/")) {
            return continueStep(UNKNOWN_COMMAND, session);
        }

        // валидация сферы
        Optional<Sphere> resolved = resolveSphere(text);
        return resolved.map(sphere -> continueStep(
                NOTE_PROMPT,
                session.withSphere(sphere, CheckinStep.NOTE)
        )).orElseGet(() -> continueStep(SPHERE_ERROR, session));

    }


    /**
     * Принимает заметку или пропускает(/skip) её и переводит диалог на шаг PREVIEW.
     *
     * @param session текущая сессия
     * @param text    введённый текст
     * @return текст карточки предпросмотра или сообщение об ошибке
     */
    private BotResponse handleNote(CheckinSession session, String text) {
        if (text.startsWith("/")) {
            return continueStep(UNKNOWN_COMMAND, session);
        }

        CheckinSession updatedSession = session.withNote(text, CheckinStep.PREVIEW);
        return continueStep(buildPreview(updatedSession), updatedSession);
    }


    /**
     * Сохраняет запись из предпросмотра и удаляет сессию.
     *
     * @param session текущая сессия
     * @return сообщение о сохранении записи
     */
    private BotResponse handleApprove(CheckinSession session) {
        MoodEntry entry = new MoodEntry(
                LocalDateTime.now(clock),
                session.score(),
                session.sphere(),
                session.note()
        );
        moodRepository.save(session.userId(), entry);
        return finishStep(session.userId(), SAVED);
    }


    /**
     * Переводит диалог на предыдущий шаг.
     */
    private BotResponse handleBack(CheckinSession session) {
        return switch (session.step()) {
            case SCORE -> continueStep(FIRST_STEP, session);
            case SPHERE -> continueStep(SCORE_PROMPT, session.withStep(CheckinStep.SCORE));
            case NOTE -> continueStep(SPHERE_PROMPT, session.withStep(CheckinStep.SPHERE));
            case PREVIEW -> continueStep(NOTE_PROMPT, session.withStep(CheckinStep.NOTE));
        };
    }

    /**
     * Обрабатывает команду /skip (доступна только на шаге NOTE).
     */
    private BotResponse handleSkip(CheckinSession session) {
        if (session.step() != CheckinStep.NOTE) {
            String message = session.step() == CheckinStep.PREVIEW
                    ? SKIP_ERROR + '\n' + PREVIEW_HINT
                    : SKIP_ERROR;
            return continueStep(message, session);
        }

        CheckinSession updatedSession = session.withNote("", CheckinStep.PREVIEW);
        return continueStep(buildPreview(updatedSession), updatedSession);
    }

    /**
     * Строит текст карточки предпросмотра.
     *
     * @param session текущая сессия
     * @return карточка с оценкой, сферой, заметкой и командами подтверждения
     */
    private String buildPreview(CheckinSession session) {
        String note = session.note();
        return """
                📋 Предпросмотр карточки:
                • Оценка: %s/%s
                • Сфера: %s
                • Заметка:%s
                Подтвердите запись:
                /approve — сохранить
                /reject — отменить
                """.formatted(session.score(),
                MAX_SCORE,
                session.sphere().getDisplayName(),
                note.isEmpty() ? "" : " " + note
        );

    }


    /**
     * Валидация сферы
     *
     * @param input потенциальная сфера
     * @return сфера если прошла валидация, иначе пустой Optional
     */
    private Optional<Sphere> resolveSphere(String input) {
        for (Sphere sphere : Sphere.values()) {
            if (sphere.getDisplayName().equalsIgnoreCase(input)) {
                return Optional.of(sphere);
            }
        }
        return Optional.empty();
    }

    /**
     * Сохраняет обновлённую сессию и формирует ответ с клавиатурой для текущего шага.
     *
     * @param text        текст ответа пользователю
     * @param nextSession новое состояние сессии
     * @return ответ бота с клавиатурой шага
     */
    private BotResponse continueStep(String text, CheckinSession nextSession) {
        sessionStore.save(nextSession);
        return new BotResponse(text, keyboardFactory.create(nextSession.step()));
    }

    /**
     * Удаляет сессию пользователя и формирует завершающий ответ без клавиатуры.
     *
     * @param userId идентификатор пользователя
     * @param text   текст завершающего ответа
     * @return ответ бота без клавиатуры
     */
    private BotResponse finishStep(UUID userId, String text) {
        sessionStore.remove(userId);
        return new BotResponse(text);
    }
}
