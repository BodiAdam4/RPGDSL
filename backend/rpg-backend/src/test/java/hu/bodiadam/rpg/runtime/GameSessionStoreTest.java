package hu.bodiadam.rpg.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import java.util.LinkedHashMap;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class GameSessionStoreTest {

    private final GameSessionStore store = new GameSessionStore();
    private final GameSession original = newSession();

    @Test
    void savesAndFindsSessionById() {
        store.create(original);

        assertSame(original, store.findById(original.id()).orElseThrow());
    }

    @Test
    void returnsEmptyForUnknownId() {
        assertTrue(store.findById(original.id()).isEmpty());
    }

    @Test
    void rejectsDuplicateSessionIdWithoutOverwrite() {
        store.create(original);
        var duplicate = increment(original);

        assertThrows(IllegalStateException.class, () -> store.create(duplicate));

        assertSame(original, store.findById(original.id()).orElseThrow());
    }

    @Test
    void keepsTwoSessionsIndependent() {
        var other = newSession();
        store.create(original);
        store.create(other);

        var updated = store.update(original.id(), GameSessionStoreTest::increment);

        assertEquals(1, turns(updated));
        assertSame(updated, store.findById(original.id()).orElseThrow());
        assertSame(other, store.findById(other.id()).orElseThrow());
        assertEquals(0, turns(other));
    }

    @Test
    void updateReturnsAndStoresUpdaterResult() {
        store.create(original);
        var replacement = increment(original);

        var updated = store.update(original.id(), current -> {
            assertSame(original, current);
            return replacement;
        });

        assertSame(replacement, updated);
        assertSame(replacement, store.findById(original.id()).orElseThrow());
    }

    @Test
    void rejectsUpdaterResultWithDifferentId() {
        store.create(original);
        var other = newSession();

        assertThrows(
                IllegalStateException.class,
                () -> store.update(original.id(), current -> other));

        assertSame(original, store.findById(original.id()).orElseThrow());
        assertTrue(store.findById(other.id()).isEmpty());
    }

    @Test
    void updatesSameSessionAtomicallyWithoutLosingTurn() throws Exception {
        store.create(original);
        var firstEntered = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var secondEntered = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(2);

        try {
            var first = workers.submit(() -> store.update(original.id(), current -> {
                firstEntered.countDown();
                await(releaseFirst);
                return increment(current);
            }));

            await(firstEntered);

            var second = workers.submit(() -> {
                secondStarted.countDown();

                return store.update(original.id(), current -> {
                    secondEntered.countDown();
                    assertEquals(1, turns(current));
                    return increment(current);
                });
            });

            await(secondStarted);

            assertFalse(
                    secondEntered.await(200, TimeUnit.MILLISECONDS),
                    "Second updater entered before the first updater finished");

            releaseFirst.countDown();

            assertEquals(1, turns(first.get(5, TimeUnit.SECONDS)));

            var finalSession = second.get(5, TimeUnit.SECONDS);
            assertEquals(2, turns(finalSession));
            assertSame(finalSession, store.findById(original.id()).orElseThrow());
            assertEquals(0, turns(original));
        } finally {
            releaseFirst.countDown();
            workers.shutdownNow();
        }
    }

    @Test
    void keepsOldSessionWhenUpdaterThrows() {
        store.create(original);
        var failure = new IllegalArgumentException("Turn failed");

        var thrown = assertThrows(
                IllegalArgumentException.class,
                () -> store.update(original.id(), current -> {
                    throw failure;
                }));

        assertSame(failure, thrown);
        assertSame(original, store.findById(original.id()).orElseThrow());
    }

    @Test
    void rejectsNullUpdaterResultWithoutChangingSession() {
        store.create(original);

        assertThrows(
                IllegalStateException.class,
                () -> store.update(original.id(), current -> null));

        assertSame(original, store.findById(original.id()).orElseThrow());
    }

    @Test
    void rejectsUnknownIdWithoutInvokingUpdater() {
        assertThrows(
                NoSuchElementException.class,
                () -> store.update(original.id(), current ->
                        fail("Updater must not run for an unknown session")));

        assertTrue(store.findById(original.id()).isEmpty());
    }

    @Test
    void rejectsNullArgumentsBeforeUpdatingSession() {
        store.create(original);

        assertThrows(IllegalArgumentException.class, () -> store.create(null));
        assertThrows(IllegalArgumentException.class, () -> store.findById(null));
        assertThrows(
                IllegalArgumentException.class,
                () -> store.update(null, current ->
                        fail("Updater must not run for a null ID")));
        assertThrows(
                IllegalArgumentException.class,
                () -> store.update(original.id(), null));

        assertSame(original, store.findById(original.id()).orElseThrow());
    }

    private static GameSession newSession() {
        var definition = new DslParserFacade().parse("""
                vars { turns: 0 }
                world {
                    scenes {
                        scene entrance { description: "Entrance" }
                    }
                }
                """);

        var state = new GameStateFactory().create(definition);
        return new GameSession(UUID.randomUUID(), definition, state);
    }

    private static GameSession increment(GameSession session) {
        var state = session.state();
        var variables = new LinkedHashMap<>(state.variables());
        variables.put("turns", turns(session) + 1);

        var updatedState = new GameState(
                state.currentSceneName(),
                variables,
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        return new GameSession(session.id(), session.definition(), updatedState);
    }

    private static int turns(GameSession session) {
        return (Integer) session.state().variables().get("turns");
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(
                    latch.await(5, TimeUnit.SECONDS),
                    "Timed out waiting for the test latch");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for the test latch", exception);
        }
    }
}