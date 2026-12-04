package actors;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;

import models.Account;
import models.Post;
import services.AuthorAnalyzer;

/**
 * Pekko actor for the individual task "author analysis" (Delivery 2). It does
 * the same operation as in Delivery 1: given the posts of a search, it ranks
 * their authors by how many of the posts each one wrote, most posts first,
 * with ties ordered alphabetically by handle.
 * <p>
 * The ranking itself is computed by the Delivery 1 {@link AuthorAnalyzer}; the
 * actor makes it available through messages, so it can be used from other
 * actors (such as the {@link UserActor}) without blocking them. The actor has
 * no state: every request carries its posts and the actor to answer.
 *
 * @author Amr Abdalla
 */
public final class AuthorAnalyzerActor
		extends AbstractBehavior<AuthorAnalyzerActor.Command> {

	/**
	 * All messages this actor can receive.
	 *
	 * @author Amr Abdalla
	 */
	public interface Command {
	}

	/**
	 * Asks for the author ranking of a list of posts. The list is copied, so
	 * the message cannot change after it is sent (messages are shared between
	 * threads).
	 *
	 * @param requestId an id chosen by the sender and repeated in the answer,
	 *                  so the sender can match answers to requests
	 * @param posts     the posts to analyse; {@code null} means no posts
	 * @param replyTo   the actor that receives the {@link AuthorRanking}
	 * @author Amr Abdalla
	 */
	public record RankAuthors(long requestId, List<Post> posts,
			ActorRef<AuthorRanking> replyTo) implements Command {

		/**
		 * Stores an unmodifiable copy of the posts.
		 *
		 * @param requestId the id of the request
		 * @param posts     the posts to analyse, may be null
		 * @param replyTo   the actor that receives the answer
		 * @author Amr Abdalla
		 */
		public RankAuthors {
			posts = posts == null
					? List.of()
					: Collections.unmodifiableList(new ArrayList<>(posts));
		}
	}

	/**
	 * Answer: the authors of the posts, ranked.
	 *
	 * @param requestId the id of the request this answers
	 * @param ranking   each author with their number of posts, in ranking
	 *                  order (most posts first); unmodifiable
	 * @author Amr Abdalla
	 */
	public record AuthorRanking(long requestId, Map<Account, Long> ranking) {
	}

	/** The Delivery 1 analysis that computes the ranking. */
	private final AuthorAnalyzer authorAnalyzer;

	/**
	 * Creates the behavior of a new author analysis actor.
	 *
	 * @param authorAnalyzer the analysis used to rank the authors
	 * @return the behavior to spawn
	 * @author Amr Abdalla
	 */
	public static Behavior<Command> create(AuthorAnalyzer authorAnalyzer) {
		return Behaviors
				.setup(context -> new AuthorAnalyzerActor(context, authorAnalyzer));
	}

	/**
	 * Creates the actor. Called by {@link #create(AuthorAnalyzer)}.
	 *
	 * @param context        the actor context given by Pekko
	 * @param authorAnalyzer the analysis used to rank the authors
	 * @author Amr Abdalla
	 */
	private AuthorAnalyzerActor(ActorContext<Command> context,
			AuthorAnalyzer authorAnalyzer) {
		super(context);
		this.authorAnalyzer = authorAnalyzer;
	}

	/**
	 * Says which method handles each message type.
	 *
	 * @return the message handlers
	 * @author Amr Abdalla
	 */
	@Override
	public Receive<Command> createReceive() {
		return newReceiveBuilder()
				.onMessage(RankAuthors.class, this::onRankAuthors).build();
	}

	/**
	 * Ranks the authors of the posts and replies with {@link AuthorRanking}.
	 *
	 * @param message the request
	 * @return the same behavior, to keep handling requests
	 * @author Amr Abdalla
	 */
	private Behavior<Command> onRankAuthors(RankAuthors message) {
		message.replyTo().tell(new AuthorRanking(message.requestId(),
				authorAnalyzer.rankAuthors(message.posts())));
		return this;
	}
}
