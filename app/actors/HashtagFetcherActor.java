package actors;

import java.time.Duration;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;

import models.Post;
import services.SearchService;

/**
 * Pekko actor that follows one hashtag for one user. When it starts, it sends
 * the 10 latest posts. Then, every few seconds, it asks Mastodon for posts
 * newer than the newest one it has seen, removes duplicates, and sends only
 * the new posts to the actor given at creation (the user's actor).
 * <p>
 * The actor stops following the hashtag when it is stopped (for example when
 * the user searches another hashtag); its timer is then cancelled
 * automatically.
 * <p>
 * The actor does not handle Mastodon errors itself ("let it crash"): when a
 * request fails, it fails too, and its supervisor decides what happens (the
 * {@link UserActor} spawns it with the restart strategy of
 * {@link SupervisorActor#superviseChild}).
 *
 * @author Tahereh Bijani
 */
public final class HashtagFetcherActor
		extends AbstractBehavior<HashtagFetcherActor.Command> {

	/** Number of posts sent for a new search. */
	static final int FIRST_RESULTS = 10;

	/** Time between two checks for new posts. */
	static final Duration DEFAULT_INTERVAL = Duration.ofSeconds(10);

	/**
	 * Mastodon ids are numbers written as text: a longer id is a bigger
	 * number, and ids of the same length can be compared as text.
	 */
	private static final Comparator<String> ID_ORDER = Comparator
			.comparing(String::length)
			.thenComparing(Comparator.naturalOrder());

	/**
	 * All messages this actor can receive.
	 *
	 */
	public interface Command {
	}

	/**
	 * Sent by the timer: time to check for new posts.
	 *
	 */
	enum Tick implements Command {
		/** The only tick message. */
		INSTANCE
	}

	/**
	 * Sent to itself when Mastodon has answered.
	 *
	 * @param posts the posts Mastodon returned
	 */
	record FetchDone(List<Post> posts) implements Command {
	}

	/**
	 * Sent to itself when the request to Mastodon failed.
	 *
	 * @param error the reason
	 * @author Tahereh Bijani
	 */
	record FetchFailed(Throwable error) implements Command {
	}

	/**
	 * Message sent to the user's actor with the posts it has not seen yet,
	 * newest first.
	 *
	 * @param hashtag the hashtag being followed
	 * @param posts   the new posts
	 * @author Tahereh Bijani
	 */
	public record NewPosts(String hashtag, List<Post> posts) {
	}

	/** Service used to ask Mastodon for posts. */
	private final SearchService searchService;

	/** The hashtag this actor follows. */
	private final String hashtag;

	/** The actor that receives the new posts. */
	private final ActorRef<NewPosts> replyTo;

	/** Ids of the posts already sent, to remove duplicates. */
	private final Set<String> seenIds = new HashSet<>();

	/** Id of the newest post seen so far; empty before the first answer. */
	private Optional<String> newestId = Optional.empty();

	/** True until the first successful answer from Mastodon. */
	private boolean firstLoad = true;

	/** True while a request to Mastodon is running, so requests don't overlap. */
	private boolean fetching = false;

	/**
	 * Creates the behavior of an actor that checks for new posts every
	 * {@link #DEFAULT_INTERVAL}.
	 *
	 * @param searchService the service used to ask Mastodon
	 * @param hashtag       the hashtag to follow, without the # sign
	 * @param replyTo       the actor that receives the new posts
	 * @return the behavior to spawn
	 */
	public static Behavior<Command> create(SearchService searchService,
			String hashtag, ActorRef<NewPosts> replyTo) {
		return create(searchService, hashtag, replyTo, DEFAULT_INTERVAL);
	}

	/**
	 * Creates the behavior of an actor with a chosen interval (shorter
	 * intervals are used in tests).
	 *
	 * @param searchService the service used to ask Mastodon
	 * @param hashtag       the hashtag to follow, without the # sign
	 * @param replyTo       the actor that receives the new posts
	 * @param interval      the time between two checks
	 * @return the behavior to spawn
	 */
	public static Behavior<Command> create(SearchService searchService,
			String hashtag, ActorRef<NewPosts> replyTo, Duration interval) {
		return Behaviors.setup(context -> Behaviors.withTimers(timers -> {
			timers.startTimerAtFixedRate(Tick.INSTANCE, interval);
			return new HashtagFetcherActor(context, searchService, hashtag,
					replyTo);
		}));
	}

	/**
	 * Creates the actor and starts the first request right away.
	 *
	 * @param context       the actor context given by Pekko
	 * @param searchService the service used to ask Mastodon
	 * @param hashtag       the hashtag to follow
	 * @param replyTo       the actor that receives the new posts
	 */
	private HashtagFetcherActor(ActorContext<Command> context,
			SearchService searchService, String hashtag,
			ActorRef<NewPosts> replyTo) {
		super(context);
		this.searchService = searchService;
		this.hashtag = hashtag;
		this.replyTo = replyTo;
		fetch();
	}

	/**
	 * Says which method handles each message type.
	 *
	 * @return the message handlers
	 */
	@Override
	public Receive<Command> createReceive() {
		return newReceiveBuilder()
				.onMessageEquals(Tick.INSTANCE, this::onTick)
				.onMessage(FetchDone.class, this::onFetchDone)
				.onMessage(FetchFailed.class, this::onFetchFailed)
				.build();
	}

	/**
	 * Asks Mastodon for posts newer than the newest one seen. The answer
	 * comes back later as a {@link FetchDone} or {@link FetchFailed} message
	 * (the actor never waits).
	 *
	 */
	private void fetch() {
		fetching = true;
		getContext().pipeToSelf(
				searchService.fetchNewerPosts(hashtag, newestId),
				(posts, error) -> error == null
						? new FetchDone(posts)
						: new FetchFailed(error));
	}

	/**
	 * Timer tick: starts a new request, unless one is still running.
	 *
	 * @return the same behavior
	 * @author Tahereh Bijani
	 */
	private Behavior<Command> onTick() {
		if (!fetching) {
			fetch();
		}
		return this;
	}

	/**
	 * Keeps only the posts not seen before (newest first, at most
	 * {@link #FIRST_RESULTS} on the first load), remembers them, and sends
	 * them to the user's actor.
	 *
	 * @param message the answer from Mastodon
	 * @return the same behavior
	 */
	private Behavior<Command> onFetchDone(FetchDone message) {
		fetching = false;
		List<Post> fresh = message.posts().stream()
				.filter(post -> !seenIds.contains(post.id()))
				.sorted(Comparator.comparing(Post::id, ID_ORDER).reversed())
				.limit(firstLoad ? FIRST_RESULTS : Long.MAX_VALUE)
				.collect(Collectors.toList());

		fresh.forEach(post -> seenIds.add(post.id()));
		newestId = seenIds.stream().max(ID_ORDER);

		if (firstLoad || !fresh.isEmpty()) {
			replyTo.tell(new NewPosts(hashtag, fresh));
		}
		firstLoad = false;
		return this;
	}

	/**
	 * The request failed (for example Mastodon is down or the token is
	 * wrong): the actor fails with an exception, so that its supervisor can
	 * handle the failure, for example by restarting it.
	 *
	 * @param message the failure
	 * @return never returns normally
	 * @throws IllegalStateException always, with the failure as its cause
	 */
	private Behavior<Command> onFetchFailed(FetchFailed message) {
		throw new IllegalStateException(
				"Could not fetch posts for #" + hashtag, message.error());
	}
}