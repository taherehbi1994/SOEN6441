package actors;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.apache.pekko.actor.testkit.typed.javadsl.TestKitJunitResource;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Test;

import models.Post;
import services.SearchService;

/**
 * Tests for {@link HashtagFetcherActor}, using the Pekko TestKit. The
 * {@link SearchService} is a Mockito mock, so Mastodon is never called, and a
 * {@link TestProbe} plays the user's actor that receives the new posts.
 *
 * @author Tahereh Bijani
 */
public class HashtagFetcherActorTest {

	/** Starts one ActorSystem for all tests and stops it at the end. */
	@ClassRule
	public static final TestKitJunitResource testKit = new TestKitJunitResource();

	/** Long interval: only the first load happens during the test. */
	private static final Duration NO_TICK = Duration.ofHours(1);

	/** Short interval: several checks happen during the test. */
	private static final Duration FAST_TICK = Duration.ofMillis(100);

	/** Fake service, so Mastodon is never called. */
	private SearchService searchService;

	/** Plays the user's actor. */
	private TestProbe<HashtagFetcherActor.NewPosts> probe;

	/**
	 * Creates a fresh mock and probe. By default the mock returns no posts.
	 *
	 */
	@Before
	public void setUp() {
		searchService = mock(SearchService.class);
		when(searchService.fetchNewerPosts(anyString(), any()))
				.thenReturn(CompletableFuture.completedFuture(List.of()));
		probe = testKit.createTestProbe();
	}

	/**
	 * Builds a post with the given id; the other fields are not used.
	 *
	 * @param id the post id
	 * @return the post
	 */
	private static Post post(String id) {
		return new Post(id, null, null, "en", "text", "", "public");
	}

	/**
	 * Returns the ids of the posts of a message, in order.
	 *
	 * @param message the message
	 * @return the ids
	 */
	private static List<String> ids(HashtagFetcherActor.NewPosts message) {
		return message.posts().stream().map(Post::id)
				.collect(Collectors.toList());
	}

	/**
	 * Tests that a new search sends only the 10 latest posts, newest first.
	 *
	 */
	@Test
	public void firstLoadSendsTenLatestPosts() {
		List<Post> fifteen = IntStream.rangeClosed(1, 15)
				.mapToObj(i -> post(String.valueOf(i)))
				.collect(Collectors.toList());
		when(searchService.fetchNewerPosts("java", Optional.empty()))
				.thenReturn(CompletableFuture.completedFuture(fifteen));

		testKit.spawn(HashtagFetcherActor.create(searchService, "java",
				probe.getRef(), NO_TICK));

		HashtagFetcherActor.NewPosts message = probe.receiveMessage();
		assertEquals("java", message.hashtag());
		assertEquals(List.of("15", "14", "13", "12", "11", "10", "9", "8",
				"7", "6"), ids(message));
	}

	/**
	 * Tests that later checks ask for posts newer than the newest one seen,
	 * and that duplicates are removed.
	 *
	 */
	@Test
	public void laterChecksSendOnlyNewPosts() {
		when(searchService.fetchNewerPosts("java", Optional.empty()))
				.thenReturn(CompletableFuture
						.completedFuture(List.of(post("2"), post("1"))));
		when(searchService.fetchNewerPosts("java", Optional.of("2")))
				.thenReturn(CompletableFuture
						.completedFuture(List.of(post("3"), post("2"))));

		testKit.spawn(HashtagFetcherActor.create(searchService, "java",
				probe.getRef(), FAST_TICK));

		assertEquals(List.of("2", "1"), ids(probe.receiveMessage()));
		assertEquals(List.of("3"), ids(probe.receiveMessage()));
	}

	/**
	 * Tests that nothing is sent when there are no new posts.
	 *
	 */
	@Test
	public void sendsNothingWhenNoNewPosts() {
		when(searchService.fetchNewerPosts("java", Optional.empty()))
				.thenReturn(CompletableFuture
						.completedFuture(List.of(post("1"))));
		when(searchService.fetchNewerPosts("java", Optional.of("1")))
				.thenReturn(CompletableFuture
						.completedFuture(List.of(post("1"))));

		testKit.spawn(HashtagFetcherActor.create(searchService, "java",
				probe.getRef(), FAST_TICK));

		assertEquals(List.of("1"), ids(probe.receiveMessage()));
		probe.expectNoMessage(Duration.ofMillis(500));
	}

	/**
	 * Tests that a search with no posts still sends an empty first message,
	 * so the page can show that there are no posts.
	 *
	 */
	@Test
	public void firstLoadWithNoPostsSendsEmptyMessage() {
		testKit.spawn(HashtagFetcherActor.create(searchService, "java",
				probe.getRef(), NO_TICK));

		assertEquals(List.of(), ids(probe.receiveMessage()));
	}

	/**
	 * Tests that the actor fails when Mastodon fails ("let it crash"): without
	 * a supervisor, a failing typed actor is stopped.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void failsWhenMastodonFails() {
		when(searchService.fetchNewerPosts("java", Optional.empty()))
				.thenReturn(CompletableFuture
						.failedFuture(new RuntimeException("Mastodon down")));

		ActorRef<HashtagFetcherActor.Command> fetcher = testKit
				.spawn(HashtagFetcherActor.create(searchService, "java",
						probe.getRef(), NO_TICK));

		probe.expectTerminated(fetcher);
	}

	/**
	 * Tests that the actor keeps working after Mastodon fails when it is
	 * supervised like in the application: it is restarted and tries again.
	 *
	 * @author Tahereh Bijani
	 * @author Amr Abdalla
	 */
	@Test
	public void restartsAfterAnErrorWhenSupervised() {
		when(searchService.fetchNewerPosts("java", Optional.empty()))
				.thenReturn(CompletableFuture
						.failedFuture(new RuntimeException("Mastodon down")))
				.thenReturn(CompletableFuture
						.completedFuture(List.of(post("1"))));

		testKit.spawn(SupervisorActor.superviseChild(HashtagFetcherActor
				.create(searchService, "java", probe.getRef(), FAST_TICK)));

		assertEquals(List.of("1"), ids(probe.receiveMessage()));
	}

	/**
	 * Tests that ids of different lengths are ordered as numbers, not as
	 * text ("10" is newer than "9").
	 *
	 */
	@Test
	public void ordersIdsAsNumbers() {
		when(searchService.fetchNewerPosts("java", Optional.empty()))
				.thenReturn(CompletableFuture.completedFuture(
						List.of(post("9"), post("10"), post("100"))));

		testKit.spawn(HashtagFetcherActor.create(searchService, "java",
				probe.getRef(), NO_TICK));

		assertEquals(List.of("100", "10", "9"), ids(probe.receiveMessage()));
	}

	/**
	 * Tests the factory method with the default interval.
	 *
	 */
	@Test
	public void defaultCreateSendsFirstLoad() {
		when(searchService.fetchNewerPosts("java", Optional.empty()))
				.thenReturn(CompletableFuture
						.completedFuture(List.of(post("1"))));

		testKit.spawn(HashtagFetcherActor.create(searchService, "java",
				probe.getRef()));

		assertEquals(List.of("1"), ids(probe.receiveMessage()));
	}

	/**
	 * Tests that a timer tick does not start a new request while the previous
	 * one is still running, so requests to Mastodon never overlap.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void doesNotFetchAgainWhileARequestIsRunning() {
		when(searchService.fetchNewerPosts("java", Optional.empty()))
				.thenReturn(new CompletableFuture<>()); // never answers

		testKit.spawn(HashtagFetcherActor.create(searchService, "java",
				probe.getRef(), FAST_TICK));

		probe.expectNoMessage(Duration.ofMillis(500)); // several ticks pass
		verify(searchService, times(1)).fetchNewerPosts(anyString(), any());
	}
}
