package io.quarkus.status;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Checks what works without data from GitHub, so these tests run without a GitHub token.
 */
@QuarkusTest
@WithTestResource(PlaceholderGitHubToken.class)
public class ApplicationTest {

    @Test
    public void servesTheStylesheet() {
        given().get("/css/main.css").then().statusCode(200).contentType(containsString("text/css"));
    }
}
