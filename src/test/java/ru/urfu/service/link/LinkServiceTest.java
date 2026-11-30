package ru.urfu.service.link;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Тестирование сервиса привязки новой платформы.
 */
class LinkServiceTest {

    /**
     * Хранилище одноразовых кодов.
     */
    private InMemoryLinkCodeStore linkCodeStore;

    /**
     * Идентификатор владельца кода.
     */
    private UUID ownerId;

    /**
     * Идентификатор пользователя, привязывающего платформу.
     */
    private UUID joiningId;

    /**
     * Одноразовый код привязки.
     */
    private UUID code;

    /**
     * Создаёт тестовые идентификаторы и хранилище кодов.
     */
    @BeforeEach
    void setUp() {
        linkCodeStore = new InMemoryLinkCodeStore();
        ownerId = UUID.fromString("00000000-0000-0000-0000-000000000501");
        joiningId = UUID.fromString("00000000-0000-0000-0000-000000000502");
        code = UUID.fromString("00000000-0000-0000-0000-000000000601");
    }

    /**
     * Проверяет, что сгенерированный код возвращается и сохраняется
     * за владельцем.
     */
    @Test
    void testGenerateCodeStoresCodeForOwner() {
        LinkService linkService = new LinkService(
                linkCodeStore,
                (ownerUserId, joiningUserId) -> true,
                () -> code
        );

        UUID generated = linkService.generateCode(ownerId);

        Assertions.assertEquals(code, generated);
        Assertions.assertEquals(ownerId, linkCodeStore.find(code).orElseThrow());
    }

    /**
     * Проверяет, что при коллизии кодов генератор вызывается повторно
     * и сохраняется уникальный код.
     */
    @Test
    void testGenerateCodeRetriesWhenCodeAlreadyTaken() {
        UUID secondCode = UUID.fromString("00000000-0000-0000-0000-000000000602");
        Deque<UUID> generatedCodes = new ArrayDeque<>(
                List.of(code, code, secondCode)
        );
        LinkService linkService = new LinkService(
                linkCodeStore,
                (ownerUserId, joiningUserId) -> true,
                generatedCodes::poll
        );

        UUID firstGenerated = linkService.generateCode(ownerId);
        UUID secondGenerated = linkService.generateCode(ownerId);

        Assertions.assertEquals(code, firstGenerated);
        Assertions.assertEquals(secondCode, secondGenerated);
        Assertions.assertEquals(ownerId, linkCodeStore.find(code).orElseThrow());
        Assertions.assertEquals(ownerId, linkCodeStore.find(secondCode).orElseThrow());
    }

    /**
     * Проверяет, что успешная проверка кода запускает слияние
     * и удаляет использованный код.
     */
    @Test
    void testVerifyCodeSuccessRemovesCodeAndMergesAccounts() {
        AtomicInteger mergeCalls = new AtomicInteger();
        UUID[] actualOwner = new UUID[1];
        UUID[] actualJoining = new UUID[1];
        AccountMerger accountMerger = (ownerUserId, joiningUserId) -> {
            mergeCalls.incrementAndGet();
            actualOwner[0] = ownerUserId;
            actualJoining[0] = joiningUserId;
            return true;
        };
        LinkService linkService = new LinkService(linkCodeStore, accountMerger);
        linkCodeStore.putIfAbsent(code, ownerId);

        LinkResult result = linkService.verifyCode(joiningId, " " + code + " ");

        Assertions.assertEquals(LinkResult.SUCCESS, result);
        Assertions.assertEquals(1, mergeCalls.get());
        Assertions.assertEquals(ownerId, actualOwner[0]);
        Assertions.assertEquals(joiningId, actualJoining[0]);
        Assertions.assertTrue(linkCodeStore.find(code).isEmpty());
    }

    /**
     * Проверяет, что пустой, нечисловой и неизвестный код
     * не запускают слияние.
     */
    @Test
    void testVerifyCodeRejectsMissingOrMalformedCode() {
        AtomicInteger mergeCalls = new AtomicInteger();
        AccountMerger accountMerger = (ownerUserId, joiningUserId) -> {
            mergeCalls.incrementAndGet();
            return true;
        };
        LinkService linkService = new LinkService(linkCodeStore, accountMerger);
        String[] invalidCodes = {
                null,
                "",
                "   ",
                "не-код",
                UUID.randomUUID().toString()
        };

        for (String invalidCode : invalidCodes) {
            LinkResult result = linkService.verifyCode(joiningId, invalidCode);

            Assertions.assertEquals(LinkResult.CODE_NOT_FOUND, result);
        }

        Assertions.assertEquals(0, mergeCalls.get());
    }

    /**
     * Проверяет, что владелец кода не может привязать аккаунт к самому себе
     * и код остаётся действующим.
     */
    @Test
    void testVerifyCodeSelfLinkKeepsCode() {
        AtomicInteger mergeCalls = new AtomicInteger();
        AccountMerger accountMerger = (ownerUserId, joiningUserId) -> {
            mergeCalls.incrementAndGet();
            return true;
        };
        LinkService linkService = new LinkService(linkCodeStore, accountMerger);
        linkCodeStore.putIfAbsent(code, joiningId);

        LinkResult result = linkService.verifyCode(joiningId, code.toString());

        Assertions.assertEquals(LinkResult.SELF_LINK, result);
        Assertions.assertEquals(0, mergeCalls.get());
        Assertions.assertEquals(joiningId, linkCodeStore.find(code).orElseThrow());
    }

    /**
     * Проверяет, что при конфликте платформ код не удаляется.
     */
    @Test
    void testVerifyCodePlatformConflictKeepsCode() {
        AtomicInteger mergeCalls = new AtomicInteger();
        AccountMerger accountMerger = (ownerUserId, joiningUserId) -> {
            mergeCalls.incrementAndGet();
            return false;
        };
        LinkService linkService = new LinkService(linkCodeStore, accountMerger);
        linkCodeStore.putIfAbsent(code, ownerId);

        LinkResult result = linkService.verifyCode(joiningId, code.toString());

        Assertions.assertEquals(LinkResult.PLATFORM_CONFLICT, result);
        Assertions.assertEquals(1, mergeCalls.get());
        Assertions.assertEquals(ownerId, linkCodeStore.find(code).orElseThrow());
    }

    /**
     * Проверяет, что {@code null} вместо идентификатора пользователя
     * отклоняется.
     */
    @Test
    void testVerifyCodeRejectsNullJoiningUserId() {
        LinkService linkService = new LinkService(
                linkCodeStore,
                (ownerUserId, joiningUserId) -> true
        );

        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> linkService.verifyCode(null, code.toString())
        );

        Assertions.assertEquals("joiningUserId не может быть null", exception.getMessage());
    }
}
