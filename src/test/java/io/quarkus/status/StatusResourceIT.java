package io.quarkus.status;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import io.quarkus.test.junit.QuarkusIntegrationTest;

/**
 * Runs the same tests on the native executable, built with -Dnative.
 */
@QuarkusIntegrationTest
@EnabledIfEnvironmentVariable(named = "STATUS_TOKEN", matches = ".+", disabledReason = "The status is read from GitHub, which needs a token in STATUS_TOKEN")
public class StatusResourceIT extends StatusResourceTest {
}
