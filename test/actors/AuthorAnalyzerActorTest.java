package actors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.pekko.actor.testkit.typed.javadsl.TestKitJunitResource;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Test;

import models.Account;
import models.Post;
import services.AuthorAnalyzer;

/**
 * Tests for {@link AuthorAnalyzerActor}, using the Pekko TestKit. A
 * {@link TestProbe} plays the actor that asked for the ranking. The real
 * {@link AuthorAnalyzer} is used, since it never calls Mastodon.
 *
 * @author Amr Abdalla
 */
public class AuthorAnalyzerActorTest {

	/** Starts one ActorSystem for all tests and stops it at the end. */
	@ClassRule
	public static final TestKitJunitResource testKit = new TestKitJunitResource();

	/** The actor under test. */
	private ActorRef<AuthorAnalyzerActor.Command> actor;

	/** Plays the actor that asked for the ranking. */
	private TestProbe<AuthorAnalyzerActor.AuthorRanking> probe;

	/** Counter used to give every test post a unique id. */
	private int nextPostId;

	/**
	 * Starts a fresh actor and probe before each test.
	 *
	 * @author Amr Abdalla
	 */
	@Before
	public void setUp() {
		actor = testKit.spawn(AuthorAnalyzerActor.create(new AuthorAnalyzer()));
		probe = testKit.createTestProbe(AuthorAnalyzerActor.AuthorRanking.class);
		nextPostId = 0;
	}

	/**
	 * Creates an account whose display name is its handle.
	 *
	 * @param id   the account id
	 * @param acct the account handle
	 * @return the account
	 */
	private static Account account(String id, String acct) {
		return new Account(id, acct, acct, acct, false, false);
	}

	/**
	 * Creates the given number of posts written by an author.
	 *
	 * @param author the author
	 * @param count  how many posts
	 * @return the posts, each with a unique id
	 */
	private List<Post> postsBy(Account author, int count) {
		List<Post> posts = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			nextPostId++;
			posts.add(new Post(String.valueOf(nextPostId), author, null, "en",
					"text", "", "public"));
		}
		return posts;
	}

	/**
	 * Sends a request and returns the answer.
	 *
	 * @param requestId the id of the request
	 * @param posts     the posts to analyse
	 * @return the answer of the actor
	 */
	private AuthorAnalyzerActor.AuthorRanking rank(long requestId,
			List<Post> posts) {
		actor.tell(new AuthorAnalyzerActor.RankAuthors(requestId, posts,
				probe.getRef()));
		return probe.receiveMessage();
	}

	/**
	 * Returns the handles of a ranking, in ranking order.
	 *
	 * @param ranking the ranking
	 * @return the handles
	 */
	private static List<String> handles(Map<Account, Long> ranking) {
		return ranking.keySet().stream().map(Account::acct)
				.collect(Collectors.toList());
	}

	/**
	 * Tests that authors are ranked by number of posts, most posts first, with
	 * the right counts.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void ranksAuthorsByNumberOfPosts() {
		Account alice = account("1", "alice");
		Account bob = account("2", "bob");
		Account carol = account("3", "carol");
		List<Post> posts = new ArrayList<>();
		posts.addAll(postsBy(bob, 1));
		posts.addAll(postsBy(alice, 3));
		posts.addAll(postsBy(carol, 2));

		Map<Account, Long> ranking = rank(1, posts).ranking();

		assertEquals(List.of("alice", "carol", "bob"), handles(ranking));
		assertEquals(Long.valueOf(3), ranking.get(alice));
		assertEquals(Long.valueOf(2), ranking.get(carol));
		assertEquals(Long.valueOf(1), ranking.get(bob));
	}

	/**
	 * Tests that authors with the same number of posts are ordered
	 * alphabetically by handle, ignoring case.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void tiesAreOrderedAlphabetically() {
		List<Post> posts = new ArrayList<>();
		posts.addAll(postsBy(account("1", "zoe"), 1));
		posts.addAll(postsBy(account("2", "Bob"), 1));
		posts.addAll(postsBy(account("3", "alice"), 1));

		assertEquals(List.of("alice", "Bob", "zoe"),
				handles(rank(1, posts).ranking()));
	}

	/**
	 * Tests that a single author with several posts is counted once.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void oneAuthorIsCountedOnce() {
		Account alice = account("1", "alice");

		Map<Account, Long> ranking = rank(1, postsBy(alice, 4)).ranking();

		assertEquals(1, ranking.size());
		assertEquals(Long.valueOf(4), ranking.get(alice));
	}

	/**
	 * Tests that no posts, or a null list, give an empty ranking.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void noPostsGiveEmptyRanking() {
		assertTrue(rank(1, List.of()).ranking().isEmpty());
		assertTrue(rank(2, null).ranking().isEmpty());
	}

	/**
	 * Tests that the answer carries the id of its request, and that the actor
	 * keeps answering request after request.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void answersEachRequestWithItsId() {
		Account alice = account("1", "alice");

		assertEquals(7, rank(7, postsBy(alice, 1)).requestId());
		assertEquals(8, rank(8, postsBy(alice, 2)).requestId());
	}

	/**
	 * Tests that a request keeps its own copy of the posts: changing the list
	 * after sending does not change the message, and the message's list
	 * cannot be modified.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void requestKeepsUnmodifiableCopyOfPosts() {
		List<Post> posts = postsBy(account("1", "alice"), 1);
		AuthorAnalyzerActor.RankAuthors request = new AuthorAnalyzerActor.RankAuthors(
				1, posts, probe.getRef());

		posts.addAll(postsBy(account("2", "bob"), 1));

		assertEquals(1, request.posts().size());
		assertThrows(UnsupportedOperationException.class,
				() -> request.posts().clear());
	}

	/**
	 * Tests that the ranking in the answer cannot be modified by the receiver.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void rankingCannotBeModified() {
		Map<Account, Long> ranking = rank(1,
				postsBy(account("1", "alice"), 1)).ranking();

		assertThrows(UnsupportedOperationException.class, ranking::clear);
	}
}
