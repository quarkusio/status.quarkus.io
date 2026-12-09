package io.quarkus.status;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusIntegrationTest;

/**
 * Runs the same tests on the native executable, built with -Dnative.
 */
@QuarkusIntegrationTest
@WithTestResource(PlaceholderGitHubToken.class)
public class ApplicationIT extends ApplicationTest {
}
