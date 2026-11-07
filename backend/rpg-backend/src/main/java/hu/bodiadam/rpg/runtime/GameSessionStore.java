package hu.bodiadam.rpg.runtime;

import org.springframework.stereotype.Component;

import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@Component
public class GameSessionStore {
    private final ConcurrentHashMap<UUID, GameSession> sessions = new ConcurrentHashMap<>();

    public void create(GameSession session) {
        if (session == null) {
            throw new IllegalArgumentException("session must not be null");
        }
        if (sessions.putIfAbsent(session.id(), session) != null) {
            throw new IllegalStateException("Session already exists: " + session.id());
        }
    }

    public Optional<GameSession> findById(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        return Optional.ofNullable(sessions.get(id));
    }

    public GameSession update(UUID id, Function<GameSession, GameSession> updater) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (updater == null) {
            throw new IllegalArgumentException("updater must not be null");
        }

        return sessions.compute(id, (key, current) -> {
            if (current == null) {
                throw new NoSuchElementException("Unknown session: " + key);
            }

            GameSession updated = updater.apply(current);
            if (updated == null) {
                throw new IllegalStateException("Updater returned null for session: " + key);
            }
            if (!updated.id().equals(key)) {
                throw new IllegalStateException("Updater changed session ID: " + key);
            }
            return updated;
        });
    }
}
