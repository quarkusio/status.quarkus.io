package io.quarkus.status;

import java.util.Map;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

/**
 * Lets the application start without a GitHub token, for the tests that don't need data from GitHub.
 */
public class PlaceholderGitHubToken implements QuarkusTestResourceLifecycleManager {

    @Override
    public Map<String, String> start() {
        String token = System.getenv("STATUS_TOKEN");
        return token == null || token.isBlank() ? Map.of("status.token", "placeholder") : Map.of();
    }

    @Override
    public void stop() {
    }
}
