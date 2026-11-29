package ru.urfu.service.link;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Управляет генерацией одноразовых кодов привязки и проверкой кода при подключении платформы.
 */
public class LinkService {

    /**
     * Хранилище активных одноразовых кодов.
     */
    private final LinkCodeStore linkCodeStore;

    /**
     * Компонент слияния аккаунтов.
     */
    private final AccountMerger accountMerger;

    /**
     * Генератор UUID для новых кодов.
     */
    private final Supplier<UUID> codeGenerator;

    /**
     * Создаёт сервис привязки со стандартным генератором.
     *
     * @param linkCodeStore хранилище одноразовых кодов
     * @param accountMerger сервис слияния аккаунтов
     */
    public LinkService(LinkCodeStore linkCodeStore, AccountMerger accountMerger) {
        this(linkCodeStore, accountMerger, UUID::randomUUID);
    }

    /**
     * Создаёт сервис привязки с настраиваемым генератором кодов (удобно для тестов).
     *
     * @param linkCodeStore хранилище одноразовых кодов
     * @param accountMerger сервис слияния аккаунтов
     * @param codeGenerator генератор кодов
     */
    public LinkService(
            LinkCodeStore linkCodeStore,
            AccountMerger accountMerger,
            Supplier<UUID> codeGenerator
    ) {
        this.linkCodeStore = Objects.requireNonNull(linkCodeStore, "linkCodeStore не может быть null");
        this.accountMerger = Objects.requireNonNull(accountMerger, "accountMerger не может быть null");
        this.codeGenerator = Objects.requireNonNull(codeGenerator, "codeGenerator не может быть null");
    }

    /**
     * Генерирует и сохраняет одноразовый код для подключения новой платформы.
     *
     * @param ownerUserId идентификатор владельца кода (главного аккаунта)
     * @return сгенерированный одноразовый код
     */
    public UUID generateCode(UUID ownerUserId) {
        Objects.requireNonNull(ownerUserId, "ownerUserId не может быть null");

        UUID code;
        do {
            code = Objects.requireNonNull(codeGenerator.get(), "Сгенерированный код не может быть null");
        } while (!linkCodeStore.putIfAbsent(code, ownerUserId));
        return code;
    }

    /**
     * Проверяет введённый код и при успехе запускает слияние аккаунтов.
     * Код удаляется только после успешного слияния.
     *
     * @param joiningUserId идентификатор пользователя на присоединяемой платформе
     * @param rawCode       строка, введённая пользователем
     * @return результат проверки и попытки слияния
     */
    public LinkResult verifyCode(UUID joiningUserId, String rawCode) {
        Objects.requireNonNull(joiningUserId, "joiningUserId не может быть null");
        if (rawCode == null || rawCode.isBlank()) {
            return LinkResult.CODE_NOT_FOUND;
        }

        UUID code;
        try {
            code = UUID.fromString(rawCode.trim());
        } catch (IllegalArgumentException e) {
            return LinkResult.CODE_NOT_FOUND;
        }

        Optional<UUID> ownerOpt = linkCodeStore.find(code);
        if (ownerOpt.isEmpty()) {
            return LinkResult.CODE_NOT_FOUND;
        }

        UUID ownerUserId = ownerOpt.get();
        if (ownerUserId.equals(joiningUserId)) {
            return LinkResult.SELF_LINK;
        }

        boolean merged = accountMerger.merge(ownerUserId, joiningUserId);
        if (!merged) {
            return LinkResult.PLATFORM_CONFLICT;
        }

        linkCodeStore.remove(code);
        return LinkResult.SUCCESS;
    }
}