package bookstore;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class LoginThrottle {
    private static final int MAX_FAILURES = 5;
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private static final Map<String, Deque<Instant>> FAILURES = new ConcurrentHashMap<>();

    private LoginThrottle() {
    }

    public static synchronized void check(String key) {
        Deque<Instant> attempts = FAILURES.get(key);
        prune(attempts);
        if (attempts != null && attempts.size() >= MAX_FAILURES) {
            throw new ApiException(429, "登录尝试过多，请 5 分钟后再试");
        }
    }

    public static synchronized void failure(String key) {
        Deque<Instant> attempts = FAILURES.computeIfAbsent(
            key,
            ignored -> new ArrayDeque<>()
        );
        prune(attempts);
        attempts.addLast(Instant.now());
    }

    public static synchronized void success(String key) {
        FAILURES.remove(key);
    }

    private static void prune(Deque<Instant> attempts) {
        if (attempts == null) {
            return;
        }
        Instant cutoff = Instant.now().minus(WINDOW);
        while (!attempts.isEmpty() && attempts.peekFirst().isBefore(cutoff)) {
            attempts.removeFirst();
        }
    }
}
