package controllers;

import org.junit.Test;
import play.Application;
import play.inject.guice.GuiceApplicationBuilder;
import play.mvc.Http;
import play.mvc.Result;
import play.test.WithApplication;
import org.junit.Before;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import play.test.Helpers;
import services.SentimentAnalyzer;

import static org.junit.Assert.assertEquals;
import static play.mvc.Http.Status.OK;
import static play.test.Helpers.GET;
import static play.test.Helpers.route;
import java.util.concurrent.CompletableFuture;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit and integration tests for {@link HomeController}.
 *
 * @author Tahereh Bijani (initial setup)
 * @author Maliheh Sharafi (error handling and sentiment analysis)
 */
public class HomeControllerTest extends WithApplication {

    private WSClient mockWs;
    private WSRequest mockWsRequest;
    private HomeController controller;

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
        mockWs = mock(WSClient.class);
        mockWsRequest = mock(WSRequest.class);

        when(mockWs.url(anyString())).thenReturn(mockWsRequest);
        when(mockWsRequest.addHeader(anyString(), anyString())).thenReturn(mockWsRequest);
        when(mockWsRequest.addQueryParameter(anyString(), anyString())).thenReturn(mockWsRequest);

        SentimentAnalyzer sentimentAnalyzer = new SentimentAnalyzer();
        controller = new HomeController(mockWs, sentimentAnalyzer);
    }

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
     * @author Maliheh Sharafi
     */
    @Test
    public void testFetchHashtagTimeline_SuccessWithPosts_ReturnsOk() throws Exception {
        WSResponse mockRes = mock(WSResponse.class);

        ObjectMapper mapper = new ObjectMapper();
        ArrayNode arrayNode = mapper.createArrayNode();

        arrayNode.add(mapper.createObjectNode()
                .put("id", "12345")
                .put("content", "<p>Exploring #java with play framework</p>")
                .put("created_at", "2026-03-30T10:00:00.000Z")
                .put("url", "https://mastodon.social/@testuser/12345")
                .put("language", "en")
                .put("visibility", "public")
                .set("account", mapper.createObjectNode()
                        .put("username", "testuser")
                        .put("acct", "testuser")
                        .put("display_name", "Test User")));

        when(mockRes.getStatus()).thenReturn(Http.Status.OK);
        when(mockRes.asJson()).thenReturn(arrayNode);
        when(mockWsRequest.get()).thenReturn(CompletableFuture.completedFuture(mockRes));

        Result result = controller.fetchHashtagTimeline("java").toCompletableFuture().get();

        assertEquals(Http.Status.OK, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("java"));
        assertTrue(body.contains("sentiment-pill") || body.contains(":-|") || body.contains(":-)") || body.contains(":-("));
    }

    /**
     * Tests that a 401 response from Mastodon returns 401 Unauthorized with a descriptive error.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFetchHashtagTimeline_Api401Unauthorized_ReturnsUnauthorized() throws Exception {
        WSResponse mockRes = mock(WSResponse.class);
        when(mockRes.getStatus()).thenReturn(Http.Status.UNAUTHORIZED);
        when(mockWsRequest.get()).thenReturn(CompletableFuture.completedFuture(mockRes));

        Result result = controller.fetchHashtagTimeline("java").toCompletableFuture().get();

        assertEquals(Http.Status.UNAUTHORIZED, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("authentication failed"));
    }

    /**
     * Tests that Mastodon API failures return the corresponding error status code
     * alongside a meaningful error message.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFetchHashtagTimeline_Api500ServerError_ReturnsApiStatus() throws Exception {
        WSResponse mockRes = mock(WSResponse.class);
        when(mockRes.getStatus()).thenReturn(Http.Status.INTERNAL_SERVER_ERROR);
        when(mockRes.getStatusText()).thenReturn("Internal Server Error");
        when(mockWsRequest.get()).thenReturn(CompletableFuture.completedFuture(mockRes));

        Result result = controller.fetchHashtagTimeline("java").toCompletableFuture().get();

        assertEquals(Http.Status.INTERNAL_SERVER_ERROR, result.status());
    }

    /**
     * Tests that an empty array response from Mastodon returns 404 Not Found.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFetchHashtagTimeline_EmptyPostsReturned_ReturnsNotFound() throws Exception {
        WSResponse mockRes = mock(WSResponse.class);
        ArrayNode emptyArray = new ObjectMapper().createArrayNode();
        when(mockRes.getStatus()).thenReturn(Http.Status.OK);
        when(mockRes.asJson()).thenReturn(emptyArray);
        when(mockWsRequest.get()).thenReturn(CompletableFuture.completedFuture(mockRes));

        Result result = controller.fetchHashtagTimeline("java").toCompletableFuture().get();

        assertEquals(Http.Status.NOT_FOUND, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("No posts found"));
    }

    /**
     * Tests that a query with a leading '#' character is correctly parsed.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFetchHashtagTimeline_LeadingHashPrefix_ProcessedCorrectly() throws Exception {
        WSResponse mockRes = mock(WSResponse.class);
        ArrayNode emptyArray = new ObjectMapper().createArrayNode();

        when(mockRes.getStatus()).thenReturn(Http.Status.OK);
        when(mockRes.asJson()).thenReturn(emptyArray);
        when(mockWsRequest.get()).thenReturn(CompletableFuture.completedFuture(mockRes));

        Result result = controller.fetchHashtagTimeline("#java").toCompletableFuture().get();

        assertEquals(Http.Status.NOT_FOUND, result.status());
    }

    /**
     * Tests that network drops or connection failures return 502 Bad Gateway.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFetchHashtagTimeline_NetworkException_ReturnsBadGateway() throws Exception {
        CompletableFuture<WSResponse> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Connection timeout"));
        when(mockWsRequest.get()).thenReturn(failedFuture);

        Result result = controller.fetchHashtagTimeline("java").toCompletableFuture().get();

        assertEquals(Http.Status.BAD_GATEWAY, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("Unable to retrieve posts from Mastodon"));
    }

    /**
     * Tests that a null hashtag input returns 400 Bad Request.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFetchHashtagTimeline_NullQuery_ReturnsBadRequest() throws Exception {
        Result result = controller.fetchHashtagTimeline(null).toCompletableFuture().get();

        assertEquals(Http.Status.BAD_REQUEST, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("Hashtag query cannot be empty"));
    }

    /**
     * Tests that an empty or whitespace hashtag input returns 400 Bad Request.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFetchHashtagTimeline_EmptyQuery_ReturnsBadRequest() throws Exception {
        Result result = controller.fetchHashtagTimeline("   ").toCompletableFuture().get();

        assertEquals(Http.Status.BAD_REQUEST, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("Hashtag query cannot be empty"));
    }

    /**
     * Tests that hashtags containing invalid characters return 400 Bad Request.
     *
     * @author Maliheh Sharafi
     */
    @Test
    public void testFetchHashtagTimeline_InvalidCharacters_ReturnsBadRequest() throws Exception {
        Result result = controller.fetchHashtagTimeline("invalid tag!").toCompletableFuture().get();

        assertEquals(Http.Status.BAD_REQUEST, result.status());
        String body = Helpers.contentAsString(result);
        assertTrue(body.contains("Invalid hashtag format"));
    }



}
