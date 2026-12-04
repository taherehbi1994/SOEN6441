package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import org.apache.pekko.actor.testkit.typed.javadsl.TestKitJunitResource;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;

import models.Account;
import models.Post;
import play.libs.Json;
import services.SearchService;

/**
 * Tests for {@link UserActor}, using the Pekko TestKit. The
 * {@link SearchService} is a Mockito mock, so Mastodon is never called, and a
 * {@link TestProbe} plays the browser: it receives what the actor sends to its
 * {@code out} reference.
 *
 * @author Amr Abdalla
 */
public class UserActorTest {

	/** Starts one ActorSystem for all tests and stops it at the end. */
	@ClassRule
	public static final TestKitJunitResource testKit = new TestKitJunitResource();

	/** How long to wait to be sure that nothing is sent. */
	private static final Duration QUIET = Duration.ofMillis(300);

	/**
	 * How long to wait for a supervised fetcher to give up: five restarts with
	 * backoff take about seven seconds.
	 */
	private static final Duration GIVE_UP = Duration.ofSeconds(20);

	/** Types of the analysis messages that follow an update with posts. */
	private static final Set<String> ANALYSES = Set.of("readability",
			"sentiment", "authors");

	/** Fake service, so Mastodon is never called. */
	private SearchService searchService;

	/** Plays the browser at the other end of the WebSocket. */
	private TestProbe<JsonNode> browser;

	/**
	 * Creates a fresh mock and probe. By default the mock returns no posts.
	 *
	 * @author Amr Abdalla
	 */
	@Before
	public void setUp() {
		searchService = mock(SearchService.class);
		when(searchService.fetchNewerPosts(anyString(), any()))
				.thenReturn(CompletableFuture.completedFuture(List.of()));
		browser = testKit.createTestProbe(JsonNode.class);
	}

	/**
	 * Builds a complete post.
	 *
	 * @param id        the post id
	 * @param createdAt the publication date, or null
	 * @return the post
	 */
	private static Post post(String id, Instant createdAt) {
		return new Post(id,
				new Account("10", "alice", "alice@mastodon.social", "Alice",
						false, false),
				createdAt, "en", "Hello #java " + id,
				"https://mastodon.social/@alice/" + id, "public");
	}

	/**
	 * Builds a post written by the given author.
	 *
	 * @param id     the post id
	 * @param author the author
	 * @return the post
	 */
	private static Post postBy(String id, Account author) {
		return new Post(id, author, null, "en", "Happy to share post " + id,
				"https://mastodon.social/@" + author.acct() + "/" + id,
				"public");
	}

	/**
	 * Receives the next message that is not an analysis result (analysis
	 * results follow every update with posts, in no fixed order).
	 *
	 * @return the message
	 */
	private JsonNode nextNonAnalysis() {
		JsonNode json = browser.receiveMessage();
		while (ANALYSES.contains(json.get("type").asText())) {
			json = browser.receiveMessage();
		}
		return json;
	}

	/**
	 * Makes the mock return the given posts for a hashtag.
	 *
	 * @param hashtag the hashtag
	 * @param posts   the posts Mastodon would return
	 */
	private void givenPosts(String hashtag, Post... posts) {
		when(searchService.fetchNewerPosts(eq(hashtag), any()))
				.thenReturn(CompletableFuture.completedFuture(List.of(posts)));
	}

	/**
	 * Starts a user actor that talks to the browser probe.
	 *
	 * @return the user actor
	 */
	private ActorRef<UserActor.Command> spawnUser() {
		return testKit.spawn(UserActor.create(searchService, browser.getRef()));
	}

	/**
	 * Receives the next message and checks that it carries posts for the
	 * given hashtag.
	 *
	 * @param hashtag the expected hashtag
	 * @return the message
	 */
	private JsonNode expectPosts(String hashtag) {
		JsonNode json = nextNonAnalysis();
		assertEquals("posts", json.get("type").asText());
		assertEquals(hashtag, json.get("hashtag").asText());
		return json;
	}

	/**
	 * Receives the next message and checks that it is an error.
	 */
	private void expectError() {
		JsonNode json = nextNonAnalysis();
		assertEquals("error", json.get("type").asText());
		assertTrue(json.get("message").asText().contains("Invalid hashtag"));
	}

	/**
	 * Tests that a search (with spaces and a '#' around the hashtag) sends the
	 * latest posts to the browser as JSON, newest first, with every field.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void searchSendsLatestPostsToBrowser() {
		Instant date = Instant.parse("2026-12-03T07:00:00Z");
		givenPosts("java", post("1", date), post("2", date));

		spawnUser().tell(new UserActor.Search("  #java "));

		JsonNode posts = expectPosts("java").get("posts");
		assertEquals(2, posts.size());
		JsonNode newest = posts.get(0);
		assertEquals("2", newest.get("id").asText());
		assertEquals("Alice", newest.get("displayName").asText());
		assertEquals("alice@mastodon.social", newest.get("acct").asText());
		assertEquals("2026-12-03T07:00:00Z", newest.get("createdAt").asText());
		assertEquals("en", newest.get("language").asText());
		assertEquals("Hello #java 2", newest.get("content").asText());
		assertEquals("https://mastodon.social/@alice/2",
				newest.get("url").asText());
		assertEquals("public", newest.get("visibility").asText());
	}

	/**
	 * Tests that a search with no posts still answers, with an empty list, so
	 * the page can say that nothing was found.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void searchWithNoPostsSendsEmptyList() {
		spawnUser().tell(new UserActor.Search("java"));

		assertEquals(0, expectPosts("java").get("posts").size());
	}

	/**
	 * Tests that invalid, empty and missing hashtags are answered with an
	 * error, and that Mastodon is never asked.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void invalidSearchSendsErrorWithoutFetching() {
		ActorRef<UserActor.Command> user = spawnUser();

		user.tell(new UserActor.Search("c++"));
		expectError();
		user.tell(new UserActor.Search("   "));
		expectError();
		user.tell(new UserActor.Search(null));
		expectError();

		verify(searchService, never()).fetchNewerPosts(anyString(), any());
	}

	/**
	 * Tests that a new search replaces the previous one: the posts of the new
	 * hashtag are sent.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void newSearchReplacesPreviousOne() {
		givenPosts("java", post("1", null));
		givenPosts("python", post("2", null));
		ActorRef<UserActor.Command> user = spawnUser();

		user.tell(new UserActor.Search("java"));
		expectPosts("java");
		user.tell(new UserActor.Search("python"));

		JsonNode posts = expectPosts("python").get("posts");
		assertEquals("2", posts.get(0).get("id").asText());
	}

	/**
	 * Tests that posts of an older search, still arriving from a fetcher that
	 * was just stopped, are not sent to the browser.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void postsOfAnOlderSearchAreDropped() {
		ActorRef<UserActor.Command> user = spawnUser();
		user.tell(new UserActor.Search("java"));
		expectPosts("java");
		user.tell(new UserActor.Search("python"));
		expectPosts("python");

		user.tell(new UserActor.WrappedNewPosts(new HashtagFetcherActor.NewPosts(
				"java", List.of(post("9", null)))));

		browser.expectNoMessage(QUIET);
	}

	/**
	 * Tests that the same hashtag can be searched twice in a row: each search
	 * gets a new fetcher with its own name, so the actor does not fail.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void sameHashtagCanBeSearchedTwice() {
		ActorRef<UserActor.Command> user = spawnUser();

		user.tell(new UserActor.Search("java"));
		expectPosts("java");
		user.tell(new UserActor.Search("java"));
		expectPosts("java");
	}

	/**
	 * Tests that an invalid search does not stop the current search: posts of
	 * the current hashtag are still sent.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void invalidSearchKeepsCurrentSearch() {
		ActorRef<UserActor.Command> user = spawnUser();
		user.tell(new UserActor.Search("java"));
		expectPosts("java");

		user.tell(new UserActor.Search("c++"));
		expectError();
		user.tell(new UserActor.WrappedNewPosts(new HashtagFetcherActor.NewPosts(
				"java", List.of(post("5", null)))));

		assertEquals("5",
				expectPosts("java").get("posts").get(0).get("id").asText());
	}

	/**
	 * Tests that the actor stops cleanly (for example when the WebSocket
	 * closes).
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void stopsWhenAsked() {
		ActorRef<UserActor.Command> user = spawnUser();
		user.tell(new UserActor.Search("java"));
		expectPosts("java");

		testKit.stop(user);

		browser.expectTerminated(user);
	}

	/**
	 * Tests that a post without a publication date gets a JSON null date.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void toJsonWritesMissingDateAsNull() {
		JsonNode json = UserActor.toJson(new HashtagFetcherActor.NewPosts(
				"java", List.of(post("1", null))));

		assertEquals("posts", json.get("type").asText());
		assertTrue(json.get("posts").get(0).get("createdAt").isNull());
	}

	/**
	 * Tests that, after posts arrive, the three analyses of the posts of the
	 * search are sent to the browser: average readability, overall and
	 * per-post sentiment, and the author ranking with its top contributor.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void analysisOfThePostsIsSent() {
		Account alice = new Account("10", "alice", "alice", "Alice", false,
				false);
		Account bob = new Account("20", "bob", "bob", "Bob", false, false);
		givenPosts("java", postBy("1", alice), postBy("2", alice),
				postBy("3", bob));

		spawnUser().tell(new UserActor.Search("java"));
		expectPosts("java");
		Map<String, JsonNode> analyses = browser.receiveSeveralMessages(3).stream()
				.collect(Collectors.toMap(json -> json.get("type").asText(),
						json -> json));

		JsonNode readability = analyses.get("readability");
		assertEquals("java", readability.get("hashtag").asText());
		assertTrue(readability.get("readingEase").isNumber());
		assertTrue(readability.get("gradeLevel").isNumber());

		JsonNode sentiment = analyses.get("sentiment");
		assertTrue(sentiment.get("overall").has("label"));
		assertTrue(sentiment.get("overall").has("emoticon"));
		assertEquals(3, sentiment.get("posts").size());
		assertTrue(sentiment.get("posts").has("3"));

		JsonNode authors = analyses.get("authors").get("authors");
		assertEquals(2, authors.size());
		assertEquals("alice", authors.get(0).get("acct").asText());
		assertEquals("Alice", authors.get(0).get("displayName").asText());
		assertEquals(2, authors.get(0).get("posts").asLong());
		assertTrue(authors.get(0).get("top").asBoolean());
		assertFalse(authors.get(1).get("top").asBoolean());
	}

	/**
	 * Tests that posts already sent are not sent again (for example when a
	 * restarted fetcher sends the latest posts once more), and that nothing
	 * is analysed again for them.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void postsAlreadySentAreNotSentAgain() {
		givenPosts("java", post("1", null));
		ActorRef<UserActor.Command> user = spawnUser();
		user.tell(new UserActor.Search("java"));
		expectPosts("java");
		browser.receiveSeveralMessages(3); // the analyses of the first answer

		user.tell(new UserActor.WrappedNewPosts(new HashtagFetcherActor.NewPosts(
				"java", List.of(post("1", null)))));

		browser.expectNoMessage(QUIET);
	}

	/**
	 * Tests that analysis results of an older search, or of an analysis that
	 * did not answer in time, are not sent to the browser.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void oldOrMissingAnalysisIsNotSent() {
		ActorRef<UserActor.Command> user = spawnUser();
		user.tell(new UserActor.Search("java"));
		expectPosts("java");

		user.tell(new UserActor.AnalysisResult(0,
				Optional.of(Json.newObject().put("type", "readability"))));
		user.tell(new UserActor.AnalysisResult(1, Optional.empty()));

		browser.expectNoMessage(QUIET);
	}

	/**
	 * Tests the supervision of the fetcher: when Mastodon keeps failing, the
	 * fetcher is restarted with backoff, and when its supervisor gives up, the
	 * browser is told that live updates stopped.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void browserIsToldWhenFetcherGivesUp() {
		when(searchService.fetchNewerPosts(eq("down"), any()))
				.thenReturn(CompletableFuture
						.failedFuture(new RuntimeException("Mastodon down")));

		spawnUser().tell(new UserActor.Search("down"));

		JsonNode json = browser.receiveMessage(GIVE_UP);
		assertEquals("error", json.get("type").asText());
		assertEquals(UserActor.UNAVAILABLE, json.get("message").asText());
		assertFalse(json.get("live").asBoolean());
		verify(searchService, atLeast(2)).fetchNewerPosts(eq("down"), any());
	}
}
