package actors;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.apache.pekko.actor.testkit.typed.javadsl.TestKitJunitResource;
import org.apache.pekko.actor.testkit.typed.javadsl.TestProbe;
import org.apache.pekko.actor.typed.ActorRef;
import org.junit.ClassRule;
import org.junit.Test;

import models.Post;

/**
 * Tests for {@link ReadabilityActor}, using the Pekko TestKit. A
 * {@link TestProbe} plays the actor that receives the replies.
 *
 * @author Tahereh Bijani
 */
public class ReadabilityActorTest {

	/** Starts one ActorSystem for all tests and stops it at the end. */
	@ClassRule
	public static final TestKitJunitResource testKit = new TestKitJunitResource();

	/** 6 words, 1 sentence, 6 syllables. */
	private static final String SIMPLE = "The cat sat on the mat.";

	/**
	 * Builds a post with the given id and text; the other fields are not
	 * used by readability.
	 *
	 * @param id      the post id
	 * @param content the post text
	 * @return the post
	 * @author Tahereh Bijani
	 */
	private static Post post(String id, String content) {
		return new Post(id, null, null, "en", content, "", "public");
	}

	/**
	 * Tests that the actor replies with the scores of one post.
	 *
	 * @author Tahereh Bijani
	 */
	@Test
	public void repliesWithScoresOfOnePost() {
		ActorRef<ReadabilityActor.Command> actor = testKit
				.spawn(ReadabilityActor.create());
		TestProbe<ReadabilityActor.PostScores> probe = testKit
				.createTestProbe();

		actor.tell(new ReadabilityActor.ComputePost(post("1", SIMPLE),
				probe.getRef()));

		ReadabilityActor.PostScores scores = probe.receiveMessage();
		assertEquals("1", scores.postId());
		assertEquals(116.145, scores.readingEase(), 0.001);
		assertEquals(-1.45, scores.gradeLevel(), 0.001);
	}

	/**
	 * Tests that a post without words gives 0 for both scores.
	 *
	 * @author Tahereh Bijani
	 */
	@Test
	public void postWithoutWordsGivesZero() {
		ActorRef<ReadabilityActor.Command> actor = testKit
				.spawn(ReadabilityActor.create());
		TestProbe<ReadabilityActor.PostScores> probe = testKit
				.createTestProbe();

		actor.tell(new ReadabilityActor.ComputePost(
				post("2", "https://mastodon.social"), probe.getRef()));

		ReadabilityActor.PostScores scores = probe.receiveMessage();
		assertEquals(0, scores.readingEase(), 0.001);
		assertEquals(0, scores.gradeLevel(), 0.001);
	}

	/**
	 * Tests that the actor replies with the average scores of a list of
	 * posts.
	 *
	 * @author Tahereh Bijani
	 */
	@Test
	public void repliesWithAverageScores() {
		ActorRef<ReadabilityActor.Command> actor = testKit
				.spawn(ReadabilityActor.create());
		TestProbe<ReadabilityActor.AverageScores> probe = testKit
				.createTestProbe();

		actor.tell(new ReadabilityActor.ComputeAverage(
				List.of(post("1", SIMPLE), post("2", "https://mastodon.social")),
				probe.getRef()));

		ReadabilityActor.AverageScores scores = probe.receiveMessage();
		assertEquals(58.0725, scores.readingEase(), 0.001);
		assertEquals(-0.725, scores.gradeLevel(), 0.001);
	}

	/**
	 * Tests that the average of an empty list is 0.
	 *
	 * @author Tahereh Bijani
	 */
	@Test
	public void averageOfNoPostsIsZero() {
		ActorRef<ReadabilityActor.Command> actor = testKit
				.spawn(ReadabilityActor.create());
		TestProbe<ReadabilityActor.AverageScores> probe = testKit
				.createTestProbe();

		actor.tell(new ReadabilityActor.ComputeAverage(List.of(),
				probe.getRef()));

		ReadabilityActor.AverageScores scores = probe.receiveMessage();
		assertEquals(0, scores.readingEase(), 0.001);
		assertEquals(0, scores.gradeLevel(), 0.001);
	}

	/**
	 * Tests that one actor keeps working after a message: it answers two
	 * requests in a row.
	 *
	 * @author Tahereh Bijani
	 */
	@Test
	public void handlesSeveralMessages() {
		ActorRef<ReadabilityActor.Command> actor = testKit
				.spawn(ReadabilityActor.create());
		TestProbe<ReadabilityActor.PostScores> probe = testKit
				.createTestProbe();

		actor.tell(new ReadabilityActor.ComputePost(post("1", SIMPLE),
				probe.getRef()));
		actor.tell(new ReadabilityActor.ComputePost(post("2", SIMPLE),
				probe.getRef()));

		assertEquals("1", probe.receiveMessage().postId());
		assertEquals("2", probe.receiveMessage().postId());
	}
}