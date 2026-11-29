package actors;

import java.util.List;

import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;

import models.Post;
import models.Readability;

/**
 * Pekko actor for the individual task "post readability". It receives a post
 * (or a list of posts), computes the Flesch Reading Ease and Flesch-Kincaid
 * Grade Level with {@link Readability}, and sends the scores back to the actor
 * given in the message.
 *
 * @author Tahereh Bijani
 */
public final class ReadabilityActor
		extends AbstractBehavior<ReadabilityActor.Command> {

	/**
	 * All messages this actor can receive.
	 *
	 */
	public interface Command {
	}

	/**
	 * Asks for the readability scores of one post.
	 *
	 * @param post    the post to analyse
	 * @param replyTo the actor that receives the {@link PostScores}
	 */
	public record ComputePost(Post post, ActorRef<PostScores> replyTo)
			implements Command {
	}

	/**
	 * Asks for the average readability scores of a list of posts.
	 *
	 * @param posts   the posts to analyse
	 * @param replyTo the actor that receives the {@link AverageScores}
	 */
	public record ComputeAverage(List<Post> posts,
			ActorRef<AverageScores> replyTo) implements Command {
	}

	/**
	 * Reply: the readability scores of one post.
	 *
	 * @param postId      the id of the post
	 * @param readingEase the Flesch Reading Ease
	 * @param gradeLevel  the Flesch-Kincaid Grade Level
	 */
	public record PostScores(String postId, double readingEase,
			double gradeLevel) {
	}

	/**
	 * Reply: the average readability scores of a list of posts.
	 *
	 * @param readingEase the average Flesch Reading Ease
	 * @param gradeLevel  the average Flesch-Kincaid Grade Level
	 */
	public record AverageScores(double readingEase, double gradeLevel) {
	}

	/**
	 * Creates the behavior of a new readability actor.
	 *
	 * @return the behavior to spawn
	 * @author Tahereh Bijani
	 */
	public static Behavior<Command> create() {
		return Behaviors.setup(ReadabilityActor::new);
	}

	/**
	 * Creates the actor. Called by {@link #create()}.
	 *
	 * @param context the actor context given by Pekko
	 */
	private ReadabilityActor(ActorContext<Command> context) {
		super(context);
	}

	/**
	 * Says which method handles each message type.
	 *
	 * @return the message handlers
	 */
	@Override
	public Receive<Command> createReceive() {
		return newReceiveBuilder()
				.onMessage(ComputePost.class, this::onComputePost)
				.onMessage(ComputeAverage.class, this::onComputeAverage)
				.build();
	}

	/**
	 * Computes the scores of one post and replies with {@link PostScores}.
	 *
	 * @param message the request
	 * @return the same behavior, to keep handling messages
	 */
	private Behavior<Command> onComputePost(ComputePost message) {
		String text = message.post().content();
		message.replyTo().tell(new PostScores(message.post().id(),
				Readability.readingEase(text), Readability.gradeLevel(text)));
		return this;
	}

	/**
	 * Computes the average scores of a list of posts and replies with
	 * {@link AverageScores}.
	 *
	 * @param message the request
	 * @return the same behavior, to keep handling messages
	 */
	private Behavior<Command> onComputeAverage(ComputeAverage message) {
		message.replyTo().tell(new AverageScores(
				Readability.averageReadingEase(message.posts()),
				Readability.averageGradeLevel(message.posts())));
		return this;
	}
}