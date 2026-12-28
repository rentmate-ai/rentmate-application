package com.rentmate.notification;

import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * Tracks active website presence so notifications and chat messages deliver via live in-app
 * push + sound without consuming transactional email quota while the receiver is on the site.
 */
@Service
public class UserPresenceService {

    static final Duration ONLINE_WINDOW = Duration.ofSeconds(45);
    private static final Duration PERSIST_INTERVAL = Duration.ofSeconds(20);

    private final UserRepository userRepository;
    private final Map<String, Instant> activeCache = new ConcurrentHashMap<>();
    private final Map<String, Instant> lastPersistedCache = new ConcurrentHashMap<>();

    public UserPresenceService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public void markActive(String userId) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        Instant now = Instant.now();
        activeCache.put(userId, now);

        Instant lastSaved = lastPersistedCache.get(userId);
        if (lastSaved == null || Duration.between(lastSaved, now).compareTo(PERSIST_INTERVAL) >= 0) {
            lastPersistedCache.put(userId, now);
            userRepository
                    .findById(userId)
                    .ifPresent(
                            user -> {
                                user.setLastActiveAt(now);
                                userRepository.save(user);
                            });
        }
    }

    public boolean isUserOnline(String userId) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        Instant cutoff = Instant.now().minus(ONLINE_WINDOW);
        Instant cached = activeCache.get(userId);
        if (cached != null && cached.isAfter(cutoff)) {
            return true;
        }
        return userRepository
                .findById(userId)
                .map(UserDocument::getLastActiveAt)
                .filter(ts -> ts.isAfter(cutoff))
                .map(
                        ts -> {
                            activeCache.put(userId, ts);
                            return true;
                        })
                .orElse(false);
    }
}
