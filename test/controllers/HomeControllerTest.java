package controllers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static play.mvc.Http.Status.OK;
import static play.test.Helpers.GET;
import static play.test.Helpers.route;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

import org.apache.pekko.actor.ActorSystem;
import org.apache.pekko.stream.Materializer;
import org.apache.pekko.stream.javadsl.Flow;
import org.apache.pekko.stream.javadsl.Sink;
import org.apache.pekko.stream.javadsl.Source;
import org.junit.Before;
import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;

import actors.UserActor;
import models.Account;
import models.Post;
import models.PostPage;
import play.Application;
import play.inject.guice.GuiceApplicationBuilder;
import play.http.websocket.Message;
import play.libs.F;
import play.libs.Json;
import play.mvc.Http;
import play.mvc.Result;
import play.test.Helpers;
import play.test.WithApplication;
import services.MastodonApiException;
import services.SearchService;
import services.SentimentAnalyzer;

/**
 * Unit and integration tests for {@link HomeController}.
 *
 * @author Tahereh Bijani (initial setup and post details)
 * @author Maliheh Sharafi (error handling and sentiment analysis)
 * @author Amr Abdalla (author analysis)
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
		controller = new HomeController(mockSearchService, sentimentAnalyzer,
				new services.AuthorAnalyzer(),
				app.injector().instanceOf(ActorSystem.class),
				app.injector().instanceOf(Materializer.class));
	}

	/**
	 * Tests that the index route loads successfully.
	 *
	 * @author Tahereh Bijani
	 */
	@Test
	public void testIndex() {
		Http.RequestBuilder request = new Http.RequestBuilder().method(GET)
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
	public void testSearchHashtag_SuccessWithPosts_ReturnsOk()
			throws Exception {
		Account author = new Account("1", "tester", "tester", "Test User",
				false, false);
		Post happyPost = new Post("12345", author, Instant.now(), "en",
				"Great awesome #java framework!",
				"https://mastodon.social/@testuser/12345", "public");
		Post sadPost = new Post("12346", author, Instant.now(), "en",
				"Terrible bug in production :(",
				"https://mastodon.social/@testuser/12346", "public");

		PostPage postPage = new PostPage(List.of(happyPost, sadPost),
				Optional.empty(), Optional.empty());

		when(mockSearchService.searchPosts(eq("java"), any(), any()))
				.thenReturn(CompletableFuture.completedFuture(postPage));

		Result result = controller.fetchHashtagTimeline("java",
				Optional.empty(), Optional.empty()).toCompletableFuture().get();

		assertEquals(Http.Status.OK, result.status());
		String body = Helpers.contentAsString(result);
		assertTrue(body.contains("java"));
		assertEquals(3, count(body, "sentiment-pill"));
		assertTrue(body.contains("Post sentiment: Happy"));
		assertTrue(body.contains("Post sentiment: Sad"));
	}

	/**
	 * Tests that a 401 response from Mastodon returns 401 Unauthorized with a
	 * descriptive error.
	 *
	 * @throws Exception if future completion fails
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testSearchHashtag_Api401Unauthorized_ReturnsUnauthorized()
			throws Exception {
		CompletableFuture<PostPage> failedFuture = new CompletableFuture<>();
		failedFuture.completeExceptionally(
				new MastodonApiException(Http.Status.UNAUTHORIZED));

		when(mockSearchService.searchPosts(eq("java"), any(), any()))
				.thenReturn(failedFuture);

		Result result = controller.fetchHashtagTimeline("java",
				Optional.empty(), Optional.empty()).toCompletableFuture().get();

		assertEquals(Http.Status.UNAUTHORIZED, result.status());
		String body = Helpers.contentAsString(result);
		assertTrue(body.contains("authentication failed"));
	}

	/**
	 * Tests that Mastodon API failures return the corresponding error status
	 * code alongside a meaningful error message.
	 *
	 * @throws Exception if future completion fails
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testSearchHashtag_Api500ServerError_ReturnsApiStatus()
			throws Exception {
		CompletableFuture<PostPage> failedFuture = new CompletableFuture<>();
		failedFuture.completeExceptionally(
				new MastodonApiException(Http.Status.INTERNAL_SERVER_ERROR));

		when(mockSearchService.searchPosts(eq("java"), any(), any()))
				.thenReturn(failedFuture);

		Result result = controller.fetchHashtagTimeline("java",
				Optional.empty(), Optional.empty()).toCompletableFuture().get();

		assertEquals(Http.Status.INTERNAL_SERVER_ERROR, result.status());
	}

	/**
	 * Tests that an empty array response from Mastodon returns 404 Not Found.
	 *
	 * @throws Exception if future completion fails
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testSearchHashtag_EmptyPostsReturned_ReturnsNotFound()
			throws Exception {
		PostPage emptyPage = new PostPage(Collections.emptyList(),
				Optional.empty(), Optional.empty());

		when(mockSearchService.searchPosts(eq("java"), any(), any()))
				.thenReturn(CompletableFuture.completedFuture(emptyPage));

		Result result = controller.fetchHashtagTimeline("java",
				Optional.empty(), Optional.empty()).toCompletableFuture().get();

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
	public void testSearchHashtag_LeadingHashPrefix_ProcessedCorrectly()
			throws Exception {
		PostPage emptyPage = new PostPage(Collections.emptyList(),
				Optional.empty(), Optional.empty());

		when(mockSearchService.searchPosts(eq("java"), any(), any()))
				.thenReturn(CompletableFuture.completedFuture(emptyPage));

		Result result = controller.fetchHashtagTimeline("#java",
				Optional.empty(), Optional.empty()).toCompletableFuture().get();

		assertEquals(Http.Status.NOT_FOUND, result.status());
	}

	/**
	 * Tests that network drops or connection failures return 502 Bad Gateway.
	 *
	 * @throws Exception if future completion fails
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testSearchHashtag_NetworkException_ReturnsBadGateway()
			throws Exception {
		CompletableFuture<PostPage> failedFuture = new CompletableFuture<>();
		failedFuture.completeExceptionally(
				new RuntimeException("Connection timeout"));

		when(mockSearchService.searchPosts(eq("java"), any(), any()))
				.thenReturn(failedFuture);

		Result result = controller.fetchHashtagTimeline("java",
				Optional.empty(), Optional.empty()).toCompletableFuture().get();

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
	public void testSearchHashtag_NullQuery_ReturnsBadRequest()
			throws Exception {
		Result result = controller
				.fetchHashtagTimeline(null, Optional.empty(), Optional.empty())
				.toCompletableFuture().get();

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
	public void testSearchHashtag_EmptyQuery_ReturnsBadRequest()
			throws Exception {
		Result result = controller
				.fetchHashtagTimeline("   ", Optional.empty(), Optional.empty())
				.toCompletableFuture().get();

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
	public void testSearchHashtag_InvalidCharacters_ReturnsBadRequest()
			throws Exception {
		Result result = controller.fetchHashtagTimeline("invalid tag!",
				Optional.empty(), Optional.empty()).toCompletableFuture().get();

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
		Account author = new Account("1", "testuser", "testuser", "Test User",
				false, false);
		Post post = new Post("12345", author, Instant.now(), "en",
				"Java is a great language",
				"https://mastodon.social/@testuser/12345", "public");

		when(mockSearchService.findPost("java", "12345")).thenReturn(
				CompletableFuture.completedFuture(Optional.of(post)));

		Result result = controller.postDetails("java", "12345")
				.toCompletableFuture().get();

		assertEquals(Http.Status.OK, result.status());
		assertTrue(Helpers.contentAsString(result)
				.contains("Java is a great language"));
	}

	/**
	 * Tests that an unknown post id returns 404 Not Found.
	 *
	 * @throws Exception if future completion fails
	 * @author Tahereh Bijani
	 */
	@Test
	public void testPostDetails_PostNotFound_ReturnsNotFound()
			throws Exception {
		when(mockSearchService.findPost("java", "99999")).thenReturn(
				CompletableFuture.completedFuture(Optional.empty()));

		Result result = controller.postDetails("java", "99999")
				.toCompletableFuture().get();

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
		CompletableFuture<Optional<Post>> failedFuture = new CompletableFuture<>();
		failedFuture.completeExceptionally(
				new MastodonApiException(Http.Status.UNAUTHORIZED));

		when(mockSearchService.findPost("java", "12345"))
				.thenReturn(failedFuture);

		Result result = controller.postDetails("java", "12345")
				.toCompletableFuture().get();

		assertEquals(Http.Status.UNAUTHORIZED, result.status());
	}

	/**
	 * Creates a post written by the given author.
	 *
	 * @param id     the post id
	 * @param author the author
	 * @return the post
	 * @author Amr Abdalla
	 */
	private static Post postBy(String id, Account author) {
		return new Post(id, author, Instant.parse("2026-11-01T12:00:00Z"), "en",
				"post " + id,
				"https://mastodon.social/@" + author.acct() + "/" + id,
				"public");
	}

	/**
	 * Creates an account whose username and display name are its acct.
	 *
	 * @param id   the account id
	 * @param acct the account handle
	 * @return the account
	 * @author Amr Abdalla
	 */
	private static Account account(String id, String acct) {
		return new Account(id, acct, acct, acct, false, false);
	}

	/**
	 * Counts how many times a piece of text appears in another.
	 *
	 * @param text  the text to search in
	 * @param piece the text to count
	 * @return the number of times {@code piece} appears in {@code text}
	 * @author Amr Abdalla
	 */
	private static int count(String text, String piece) {
		return text.split(java.util.regex.Pattern.quote(piece), -1).length - 1;
	}

	/**
	 * Tests that the author page ranks the authors of the requested page, most
	 * posts first, marks only the top author, and links back to the same page
	 * of results.
	 *
	 * @throws Exception if future completion fails
	 * @author Amr Abdalla
	 */
	@Test
	public void testAuthorStats_ClearWinner_RanksAuthorsMostPostsFirst()
			throws Exception {
		Account alice = account("1", "alice");
		Account bob = account("2", "bob");
		Account zoe = account("3", "zoe");
		PostPage page = new PostPage(
				List.of(postBy("10", bob), postBy("11", zoe),
						postBy("12", alice), postBy("13", zoe)),
				Optional.empty(), Optional.empty());
		when(mockSearchService.searchPosts("java", Optional.of("50"),
				Optional.empty()))
				.thenReturn(CompletableFuture.completedFuture(page));

		Result result = controller
				.authorStats("java", Optional.of("50"), Optional.empty())
				.toCompletableFuture().get();

		assertEquals(Http.Status.OK, result.status());
		String body = Helpers.contentAsString(result);
		assertTrue(body.indexOf("@zoe") < body.indexOf("@alice"));
		assertTrue(body.indexOf("@alice") < body.indexOf("@bob"));
		assertEquals(1, count(body, "Top contributor"));
		assertTrue(body.contains("max_id=50"));
	}

	/**
	 * Tests that every author tied for the most posts is marked as a top
	 * contributor.
	 *
	 * @throws Exception if future completion fails
	 * @author Amr Abdalla
	 */
	@Test
	public void testAuthorStats_TieAtTop_MarksEveryTiedAuthor()
			throws Exception {
		Account alice = account("1", "alice");
		Account bob = account("2", "bob");
		Account carol = account("3", "carol");
		PostPage page = new PostPage(
				List.of(postBy("10", bob), postBy("11", carol),
						postBy("12", alice), postBy("13", bob),
						postBy("14", alice)),
				Optional.empty(), Optional.empty());
		when(mockSearchService.searchPosts("java", Optional.empty(),
				Optional.empty()))
				.thenReturn(CompletableFuture.completedFuture(page));

		Result result = controller
				.authorStats("java", Optional.empty(), Optional.empty())
				.toCompletableFuture().get();

		assertEquals(Http.Status.OK, result.status());
		String body = Helpers.contentAsString(result);
		assertEquals(2, count(body, "Top contributor"));
		assertTrue(body.indexOf("@alice") < body.indexOf("@bob"));
		assertTrue(body.indexOf("@bob") < body.indexOf("@carol"));
	}

	/**
	 * Tests that a page without posts shows a message instead of a ranking.
	 *
	 * @throws Exception if future completion fails
	 * @author Amr Abdalla
	 */
	@Test
	public void testAuthorStats_EmptyPage_ShowsNoAuthorsMessage()
			throws Exception {
		PostPage emptyPage = new PostPage(Collections.emptyList(),
				Optional.empty(), Optional.empty());
		when(mockSearchService.searchPosts("java", Optional.empty(),
				Optional.empty()))
				.thenReturn(CompletableFuture.completedFuture(emptyPage));

		Result result = controller
				.authorStats("java", Optional.empty(), Optional.empty())
				.toCompletableFuture().get();

		assertEquals(Http.Status.OK, result.status());
		String body = Helpers.contentAsString(result);
		assertTrue(body.contains("No authors found for #java"));
		assertEquals(0, count(body, "Top contributor"));
	}

	/**
	 * Tests that an invalid hashtag returns 400 Bad Request without asking the
	 * search service.
	 *
	 * @throws Exception if future completion fails
	 * @author Amr Abdalla
	 */
	@Test
	public void testAuthorStats_InvalidHashtag_ReturnsBadRequest()
			throws Exception {
		Result result = controller
				.authorStats("bad tag!", Optional.empty(), Optional.empty())
				.toCompletableFuture().get();

		assertEquals(Http.Status.BAD_REQUEST, result.status());
		assertTrue(Helpers.contentAsString(result)
				.contains("Invalid hashtag format"));
		verifyNoInteractions(mockSearchService);
	}

	/**
	 * Tests that a Mastodon error on the author page returns the API status.
	 *
	 * @throws Exception if future completion fails
	 * @author Amr Abdalla
	 */
	@Test
	public void testAuthorStats_ApiError_ReturnsApiStatus() throws Exception {
		when(mockSearchService.searchPosts("java", Optional.empty(),
				Optional.empty())).thenReturn(
						CompletableFuture.failedFuture(new MastodonApiException(
								Http.Status.SERVICE_UNAVAILABLE)));

		Result result = controller
				.authorStats("java", Optional.empty(), Optional.empty())
				.toCompletableFuture().get();

		assertEquals(Http.Status.SERVICE_UNAVAILABLE, result.status());
		assertTrue(Helpers.contentAsString(result)
				.contains("Mastodon API returned error"));
	}

	/**
	 * Tests that an error with no cause is still handled, returning 502 Bad
	 * Gateway. A CompletionException is passed on as it is (not wrapped again),
	 * so this one reaches the error handler without a cause.
	 *
	 * @throws Exception if future completion fails
	 * @author Amr Abdalla
	 */
	@Test
	public void testSearchHashtag_ErrorWithoutCause_ReturnsBadGateway()
			throws Exception {
		CompletionException withoutCause = new CompletionException(
				"Connection lost") {
			private static final long serialVersionUID = 1L;
		};
		when(mockSearchService.searchPosts(eq("java"), any(), any()))
				.thenReturn(CompletableFuture.failedFuture(withoutCause));

		Result result = controller.fetchHashtagTimeline("java",
				Optional.empty(), Optional.empty()).toCompletableFuture().get();

		assertEquals(Http.Status.BAD_GATEWAY, result.status());
		assertTrue(Helpers.contentAsString(result)
				.contains("Unable to retrieve posts from Mastodon"));
	}

	/**
	 * Tests that a message from the browser is turned into a search for its
	 * hashtag.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void testToCommand_ReadsHashtag() {
		assertEquals(new UserActor.Search("java"),
				HomeController.toCommand(Json.parse("{\"hashtag\":\"java\"}")));
	}

	/**
	 * Tests that a message without a hashtag becomes an empty search, which
	 * the user actor then rejects with an error message.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void testToCommand_MissingHashtagBecomesEmpty() {
		assertEquals(new UserActor.Search(""),
				HomeController.toCommand(Json.parse("{}")));
	}

	/**
	 * Tests the live-updates WebSocket from end to end: a search sent by the
	 * browser reaches a new UserActor, and the latest posts come back as JSON.
	 * Mastodon is replaced by the mocked SearchService.
	 *
	 * @throws Exception if the answer does not arrive in time
	 * @author Amr Abdalla
	 */
	@Test
	public void testWebSocket_SearchSendsLatestPosts() throws Exception {
		Post post = new Post("42",
				new Account("1", "tester", "tester", "Test User", false, false),
				Instant.parse("2026-12-03T07:00:00Z"), "en", "Live #java post",
				"https://mastodon.social/@tester/42", "public");
		when(mockSearchService.fetchNewerPosts(eq("java"), any()))
				.thenReturn(CompletableFuture.completedFuture(List.of(post)));

		F.Either<Result, Flow<Message, Message, ?>> handler = controller.ws()
				.apply(new Http.RequestBuilder().uri("/ws").build())
				.toCompletableFuture().get(5, TimeUnit.SECONDS);
		Flow<Message, Message, ?> socket = handler.right.get();

		// Send one search, then keep the socket open until the answer arrives.
		Message answer = Source
				.<Message>single(new Message.Text("{\"hashtag\":\"java\"}"))
				.concat(Source.<Message>maybe()).via(socket)
				.runWith(Sink.head(),
						app.injector().instanceOf(Materializer.class))
				.toCompletableFuture().get(5, TimeUnit.SECONDS);

		JsonNode json = Json.parse(((Message.Text) answer).data());
		assertEquals("posts", json.get("type").asText());
		assertEquals("java", json.get("hashtag").asText());
		assertEquals("42", json.get("posts").get(0).get("id").asText());
	}

	/**
	 * Tests that the live authors page is shown for a valid hashtag, with the
	 * cleaned hashtag for its WebSocket search.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void testLiveAuthors_ValidHashtag_ShowsPage() {
		Result result = controller.liveAuthors(" #java ");

		assertEquals(OK, result.status());
		String body = Helpers.contentAsString(result);
		assertTrue(body.contains("data-hashtag=\"java\""));
		assertTrue(body.contains("Top authors for"));
	}

	/**
	 * Tests that the live authors page rejects an invalid hashtag with 400 Bad
	 * Request.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void testLiveAuthors_InvalidHashtag_ReturnsBadRequest() {
		assertEquals(Http.Status.BAD_REQUEST,
				controller.liveAuthors("bad tag!").status());
	}
}
