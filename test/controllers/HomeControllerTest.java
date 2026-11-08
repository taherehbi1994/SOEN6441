package controllers;

import models.Account;
import models.Post;
import models.PostPage;
import org.junit.Before;
import org.junit.Test;
import play.Application;
import play.inject.guice.GuiceApplicationBuilder;
import play.mvc.Http;
import play.mvc.Result;
import play.test.Helpers;
import play.test.WithApplication;
import services.MastodonApiException;
import services.SearchService;
import services.SentimentAnalyzer;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static play.mvc.Http.Status.OK;
import static play.test.Helpers.GET;
import static play.test.Helpers.route;
import java.util.Optional;
/**
 * Unit and integration tests for {@link HomeController}.
 *
 * @author Tahereh Bijani (initial setup and post details)
 * @author Maliheh Sharafi (error handling and sentiment analysis)
 */
public class HomeControllerTest extends WithApplication {

    private SearchService mockSearchService;
    private HomeController controller;

    /**
     * Configures the test application instance.
     *
     * @return configured Guice Application
     * @author Maliheh Sharafi
     */
    @Override
    protected Application provideApplication() {
        return new GuiceApplicationBuilder().build();
    }

    /**
     * Initializes mocks and controller instance before each test.
     *
     * @author Maliheh Sharafi
     */
    @Before
    public void setUp() {
        mockSearchService = mock(SearchService.class);
        SentimentAnalyzer sentimentAnalyzer = new SentimentAnalyzer();
        controller = new HomeController(mockSearchService, sentimentAnalyzer);
    }

    /**
     * Tests that the index route loads successfully.
     *
     * @author Tahereh Bijani
     */
    @Test
    public void testIndex() {
        Http.RequestBuilder request = new Http.RequestBuilder()
                .method(GET)
                .uri("/");

        Result result = route(app, request);
        assertEquals(OK, result.status());
    }

    /**
     * Tests that fetching a hashtag timeline successfully parses posts,
     * evaluates sentiment, and returns 200 OK.
     *
     * @throws Exception if future completion fails
     * @author Maliheh Sharafi
     */
    @Test
    public void testSearchHashtag_SuccessWithPosts_ReturnsOk() throws Exception {
        Account author = new Account("1", "tester", "tester", "Test User", false, false);
        Post samplePost = new Post(
                "12345",
                author,
                Instant.now(),
                "en",
                "Exploring #java with play framework :)",
                "https://mastodon.social/@testuser/12345",
                "public"
        );

        PostPage postPage = new PostPage(List.of(samplePost), Optional.empty(), Optional.empty());

        when(mockSearchService.searchPosts(eq("java"), any(), any()))
                .thenReturn(CompletableFuture.completedFuture(postPage));

        Result result = controller.fetchHashtagTimeline("java",Optional.empty(), Optional.empty()).toCompletableFuture().get();

        assertEquals(Http.Status.OK, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("java"));
        assertTrue(body.contains("sentiment-pill") || body.contains(":-|") || body.contains(":-)") || body.contains(":-("));
    }

    /**
     * Tests that a 401 response from Mastodon returns 401 Unauthorized with a descriptive error.
     *
     * @throws Exception if future completion fails
     * @author Maliheh Sharafi
     */
    @Test
    public void testSearchHashtag_Api401Unauthorized_ReturnsUnauthorized() throws Exception {
        CompletableFuture<PostPage> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new MastodonApiException(Http.Status.UNAUTHORIZED));

        when(mockSearchService.searchPosts(eq("java"), any(), any()))
                .thenReturn(failedFuture);

        Result result = controller.fetchHashtagTimeline("java", Optional.empty(), Optional.empty())
                .toCompletableFuture().get();

        assertEquals(Http.Status.UNAUTHORIZED, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("authentication failed"));
    }

    /**
     * Tests that Mastodon API failures return the corresponding error status code
     * alongside a meaningful error message.
     *
     * @throws Exception if future completion fails
     * @author Maliheh Sharafi
     */
    @Test
    public void testSearchHashtag_Api500ServerError_ReturnsApiStatus() throws Exception {
        CompletableFuture<PostPage> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new MastodonApiException(Http.Status.INTERNAL_SERVER_ERROR));

        when(mockSearchService.searchPosts(eq("java"), any(), any()))
                .thenReturn(failedFuture);

        Result result = controller.fetchHashtagTimeline("java", Optional.empty(), Optional.empty())
                .toCompletableFuture().get();

        assertEquals(Http.Status.INTERNAL_SERVER_ERROR, result.status());
    }

    /**
     * Tests that an empty array response from Mastodon returns 404 Not Found.
     *
     * @throws Exception if future completion fails
     * @author Maliheh Sharafi
     */
    @Test
    public void testSearchHashtag_EmptyPostsReturned_ReturnsNotFound() throws Exception {
        PostPage emptyPage = new PostPage(Collections.emptyList(), Optional.empty(), Optional.empty());

        when(mockSearchService.searchPosts(eq("java"), any(), any()))
                .thenReturn(CompletableFuture.completedFuture(emptyPage));

        Result result = controller.fetchHashtagTimeline("java", Optional.empty(), Optional.empty())
                .toCompletableFuture().get();

        assertEquals(Http.Status.NOT_FOUND, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("No posts found"));
    }

    /**
     * Tests that a query with a leading '#' character is correctly parsed.
     *
     * @throws Exception if future completion fails
     * @author Maliheh Sharafi
     */
    @Test
    public void testSearchHashtag_LeadingHashPrefix_ProcessedCorrectly() throws Exception {
        PostPage emptyPage = new PostPage(Collections.emptyList(), Optional.empty(), Optional.empty());

        when(mockSearchService.searchPosts(eq("java"), any(),any()))
                .thenReturn(CompletableFuture.completedFuture(emptyPage));

        Result result = controller.fetchHashtagTimeline("#java", Optional.empty(), Optional.empty()).toCompletableFuture().get();

        assertEquals(Http.Status.NOT_FOUND, result.status());
    }

    /**
     * Tests that network drops or connection failures return 502 Bad Gateway.
     *
     * @throws Exception if future completion fails
     * @author Maliheh Sharafi
     */
    @Test
    public void testSearchHashtag_NetworkException_ReturnsBadGateway() throws Exception {
        CompletableFuture<PostPage> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Connection timeout"));

        when(mockSearchService.searchPosts(eq("java"), any(),any()))
                .thenReturn(failedFuture);

        Result result = controller.fetchHashtagTimeline("java",Optional.empty(), Optional.empty()).toCompletableFuture().get();

        assertEquals(Http.Status.BAD_GATEWAY, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("Unable to retrieve posts from Mastodon"));
    }

    /**
     * Tests that a null hashtag input returns 400 Bad Request.
     *
     * @throws Exception if future completion fails
     * @author Maliheh Sharafi
     */
    @Test
    public void testSearchHashtag_NullQuery_ReturnsBadRequest() throws Exception {
        Result result = controller.fetchHashtagTimeline(null,Optional.empty(),Optional.empty()).toCompletableFuture().get();

        assertEquals(Http.Status.BAD_REQUEST, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("Hashtag query cannot be empty"));
    }

    /**
     * Tests that an empty or whitespace hashtag input returns 400 Bad Request.
     *
     * @throws Exception if future completion fails
     * @author Maliheh Sharafi
     */
    @Test
    public void testSearchHashtag_EmptyQuery_ReturnsBadRequest() throws Exception {
        Result result = controller.fetchHashtagTimeline("   ",Optional.empty(),Optional.empty()).toCompletableFuture().get();

        assertEquals(Http.Status.BAD_REQUEST, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("Hashtag query cannot be empty"));
    }

    /**
     * Tests that hashtags containing invalid characters return 400 Bad Request.
     *
     * @throws Exception if future completion fails
     * @author Maliheh Sharafi
     */
    @Test
    public void testSearchHashtag_InvalidCharacters_ReturnsBadRequest() throws Exception {
        Result result = controller.fetchHashtagTimeline("invalid tag!",Optional.empty(),Optional.empty()).toCompletableFuture().get();

        assertEquals(Http.Status.BAD_REQUEST, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("Invalid hashtag format"));
    }

    /**
     * Tests that the details page of an existing post returns 200 OK.
     *
     * @throws Exception if future completion fails
     * @author Tahereh Bijani
     */
    @Test
    public void testPostDetails_PostFound_ReturnsOk() throws Exception {
        Account author = new Account("1", "testuser", "testuser", "Test User", false, false);
        Post post = new Post("12345", author, Instant.now(), "en",
                "Java is a great language", "https://mastodon.social/@testuser/12345", "public");

        when(mockSearchService.searchPosts(eq("java"), any(), any()))
                .thenReturn(CompletableFuture.completedFuture(
                        new PostPage(List.of(post), Optional.empty(), Optional.empty())));

        Result result = controller.postDetails("java", "12345").toCompletableFuture().get();

        assertEquals(Http.Status.OK, result.status());
        assertTrue(Helpers.contentAsString(result).contains("Java is a great language"));
    }

    /**
     * Tests that an unknown post id returns 404 Not Found.
     *
     * @throws Exception if future completion fails
     * @author Tahereh Bijani
     */
    @Test
    public void testPostDetails_PostNotFound_ReturnsNotFound() throws Exception {
        when(mockSearchService.searchPosts(eq("java"), any(), any()))
                .thenReturn(CompletableFuture.completedFuture(
                        new PostPage(List.of(), Optional.empty(), Optional.empty())));

        Result result = controller.postDetails("java", "99999").toCompletableFuture().get();

        assertEquals(Http.Status.NOT_FOUND, result.status());
        assertTrue(Helpers.contentAsString(result).contains("Post not found"));
    }

    /**
     * Tests that a Mastodon error on the details page returns the API status.
     *
     * @throws Exception if future completion fails
     * @author Tahereh Bijani
     */
    @Test
    public void testPostDetails_ApiError_ReturnsApiStatus() throws Exception {
        CompletableFuture<PostPage> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new MastodonApiException(Http.Status.UNAUTHORIZED));

        when(mockSearchService.searchPosts(eq("java"), any(), any()))
                .thenReturn(failedFuture);

        Result result = controller.postDetails("java", "12345").toCompletableFuture().get();

        assertEquals(Http.Status.UNAUTHORIZED, result.status());
    }
}