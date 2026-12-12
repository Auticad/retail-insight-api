package io.github.auticad.retailapi.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RetryTest {

    /** Registra le attese invece di aspettare davvero: il test dura millisecondi. */
    private final List<Long> sleeps = new ArrayList<>();
    private final Retry.Sleeper recorder = sleeps::add;

    @Test
    void returnsImmediatelyWhenFirstAttemptWorks() throws Exception {
        String result = Retry.retry(() -> "ok", 3, 100, e -> true, recorder);
        assertEquals("ok", result);
        assertTrue(sleeps.isEmpty());
    }

    @Test
    void retriesWithDoublingDelayUntilSuccess() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        String result = Retry.retry(() -> {
            if (calls.incrementAndGet() < 3) {
                throw new IOException("guasto " + calls.get());
            }
            return "ok";
        }, 5, 100, e -> true, recorder);
        assertEquals("ok", result);
        assertEquals(3, calls.get());
        assertEquals(List.of(100L, 200L), sleeps);
    }

    @Test
    void givesUpAfterMaxAttemptsKeepingHistory() {
        AtomicInteger calls = new AtomicInteger();
        IOException thrown = assertThrows(IOException.class, () -> Retry.retry(() -> {
            throw new IOException("tentativo " + calls.incrementAndGet());
        }, 3, 10, e -> true, recorder));
        assertEquals(3, calls.get());
        assertEquals("tentativo 3", thrown.getMessage());
        assertEquals(2, thrown.getSuppressed().length);          // i primi due errori non vanno persi
        assertEquals(List.of(10L, 20L), sleeps);                 // niente attesa dopo l'ultimo tentativo
    }

    @Test
    void sameExceptionInstanceThrownEveryTimeDoesNotBreakHistory() {
        IOException shared = new IOException("sempre la stessa istanza");
        IOException thrown = assertThrows(IOException.class, () -> Retry.retry(() -> {
            throw shared;
        }, 3, 1, e -> true, recorder));
        assertSame(shared, thrown);
        assertEquals(0, thrown.getSuppressed().length);          // addSuppressed(se stessa) sarebbe un errore
    }

    @Test
    void doesNotRetryWhenExceptionIsNotRetryable() {
        AtomicInteger calls = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> Retry.retry(() -> {
            calls.incrementAndGet();
            throw new IllegalStateException("errore nostro");
        }, 5, 10, e -> e instanceof IOException, recorder));
        assertEquals(1, calls.get());
        assertTrue(sleeps.isEmpty());
    }

    @Test
    void delayIsCapped() {
        assertThrows(IOException.class, () -> Retry.retry(() -> {
            throw new IOException("sempre");
        }, 12, 10_000, e -> true, recorder));
        assertEquals(11, sleeps.size());
        assertEquals(10_000L, sleeps.get(0));
        assertEquals(20_000L, sleeps.get(1));
        assertEquals(40_000L, sleeps.get(2));
        assertTrue(sleeps.stream().allMatch(ms -> ms <= Retry.MAX_DELAY_MS));
        assertEquals(Retry.MAX_DELAY_MS, sleeps.get(sleeps.size() - 1));
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> Retry.retry(() -> "x", 0, 10, e -> true, recorder));
        assertThrows(IllegalArgumentException.class, () -> Retry.retry(() -> "x", 3, -1, e -> true, recorder));
    }

    @Test
    void interruptDuringSleepPropagates() {
        assertThrows(InterruptedException.class, () -> Retry.retry(() -> {
            throw new IOException("giù");
        }, 3, 10, e -> true, ms -> {
            throw new InterruptedException();
        }));
    }
}
