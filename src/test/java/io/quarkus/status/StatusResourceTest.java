package io.quarkus.status;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import io.quarkus.test.junit.QuarkusTest;

/**
 * Checks that the pages show what GitHub tells about the CI jobs, so these tests need a GitHub token.
 */
@QuarkusTest
@EnabledIfEnvironmentVariable(named = "STATUS_TOKEN", matches = ".+", disabledReason = "The status is read from GitHub, which needs a token in STATUS_TOKEN")
public class StatusResourceTest {

    private static final List<String> SECTIONS = List.of("Main Builds", "Reproducibility Checks", "Platform", "Quarkiverse");

    // GitHub sometimes fails for a while
    private static final Duration LOAD_TIMEOUT = Duration.ofMinutes(2);
    private static final Duration LOAD_INTERVAL = Duration.ofSeconds(5);

    @Test
    public void statusPageListsTheJobsOfEachSection() throws InterruptedException {
        Document page = load("/");

        for (String section : SECTIONS) {
            // :containsOwn ignores the case and matches a part of the text: fine, as the section names differ
            Element header = page.selectFirst("th:containsOwn(" + section + ")");
            assertThat(header).as("header of " + section).isNotNull();
            assertThat(header.closest("table").select("tbody a[href^=https://github.com/]")).as("jobs of " + section)
                    .isNotEmpty();
        }
    }

    @Test
    public void statusPageLinksToTheIssuePages() throws InterruptedException {
        Document page = load("/");

        assertThat(page.select("a:containsOwn(Issues Deep Dive)")).extracting(link -> link.attr("href"))
                .containsExactly("/bugs/");
        assertThat(page.select("a:containsOwn(Issues Per Area)")).extracting(link -> link.attr("href"))
                .containsExactly("/bugs/per-area/");
    }

    private static Document load(String path) throws InterruptedException {
        Instant deadline = Instant.now().plus(LOAD_TIMEOUT);
        while (true) {
            try {
                return Jsoup.parse(given().get(path).then().statusCode(200).extract().asString());
            } catch (AssertionError e) {
                if (Instant.now().isAfter(deadline)) {
                    throw e;
                }
            }
            Thread.sleep(LOAD_INTERVAL.toMillis());
        }
    }
}
