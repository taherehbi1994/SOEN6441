package actors;

import java.util.ArrayDeque;
import java.util.Deque;

import org.apache.pekko.actor.typed.ActorRef;
import org.apache.pekko.actor.typed.Behavior;
import org.apache.pekko.actor.typed.PostStop;
import org.apache.pekko.actor.typed.javadsl.AbstractBehavior;
import org.apache.pekko.actor.typed.javadsl.ActorContext;
import org.apache.pekko.actor.typed.javadsl.Behaviors;
import org.apache.pekko.actor.typed.javadsl.Receive;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import actors.HashtagFetcherActor.NewPosts;
import models.Post;
import play.libs.Json;
import services.HashtagValidator;
import services.SearchService;

public final class UserActor extends AbstractBehavior<UserActor.Command> {

	public interface Command {}

	private final SearchService searchService;
	private final ActorRef<JsonNode> out;
	private final ActorRef<NewPosts> newPostsAdapter;

	/** From the browser: start following a hashtag. */
	public record Search(String hashtag) implements Command {}

	/** A NewPosts from a fetcher, wrapped by the message adapter. */
	record WrappedNewPosts(HashtagFetcherActor.NewPosts response) implements Command {}

	public static Behavior<Command> create(SearchService searchService,
			ActorRef<JsonNode> out) {
		return Behaviors
				.setup(context -> new UserActor(context, searchService, out));
	}

	private final Deque<String> searchHistory = new ArrayDeque<>();
	private ActorRef<HashtagFetcherActor.Command> currentFetcher;
	private String currentHashtag;
	private int fetcherCount;

	private UserActor(ActorContext<Command> context,
			SearchService searchService, ActorRef<JsonNode> out) {
		super(context);
		this.searchService = searchService;
		this.out = out;
		this.newPostsAdapter = context.messageAdapter(
				HashtagFetcherActor.NewPosts.class, WrappedNewPosts::new);
	}

	@Override
	public Receive<Command> createReceive() {
		return newReceiveBuilder().onMessage(Search.class, this::onSearch)
				.onMessage(WrappedNewPosts.class, this::onNewPosts)
				.onSignal(PostStop.class, signal -> onPostStop()).build();
	}

	/**
	 * Called when the actor stops, for example when the user closes the tab and
	 * the WebSocket closes. Its fetcher children are stopped automatically
	 * before this runs.
	 *
	 * @return the same behavior
	 * @author Amr Abdalla
	 */
	private Behavior<Command> onPostStop() {
		getContext().getLog().info("User actor stopped. Search history: {}",
				searchHistory);
		return this;
	}

	/**
	 * Starts following a new hashtag: validates it, adds it to the history,
	 * stops the fetcher of the previous search and spawns a new one.
	 *
	 * @param message the search sent by the browser
	 * @return the same behavior
	 * @author Amr Abdalla
	 */
	private Behavior<Command> onSearch(Search message) {
		String tag = HashtagValidator.sanitize(message.hashtag());

		if (!HashtagValidator.isValid(tag)) {
			out.tell(Json.newObject().put("type", "error").put("message",
					"Invalid hashtag format. Only alphanumeric characters allowed."));
			return this;
		}

		searchHistory.addFirst(tag);

		if (currentFetcher != null) {
			getContext().stop(currentFetcher);
		}

		fetcherCount++;
		currentFetcher = getContext().spawn(
				HashtagFetcherActor.create(searchService, tag, newPostsAdapter),
				"fetcher-" + tag + "-" + fetcherCount);

		currentHashtag = tag;
		return this;

	}

	/**
	 * Sends the posts found by the fetcher to the browser. Posts for a hashtag
	 * that is no longer the current search are dropped: a fetcher that was just
	 * stopped may still have sent one last answer.
	 *
	 * @param message the posts from the fetcher, wrapped by the message adapter
	 * @return the same behavior
	 * @author Amr Abdalla
	 */
	private Behavior<Command> onNewPosts(WrappedNewPosts message) {
		NewPosts newPosts = message.response();
		if (!newPosts.hashtag().equals(currentHashtag)) {
			return this;
		}
		out.tell(toJson(newPosts));
		return this;
	}

	/**
	 * Turns NewPosts into the JSON sent to the browser:
	 * {@code {"type":"posts","hashtag":...,"posts":[...]}}. Static and without
	 * side effects, so it is easy to test.
	 *
	 * @param newPosts the posts to send, newest first
	 * @return the JSON message for the browser
	 * @author Amr Abdalla
	 */
	static JsonNode toJson(NewPosts newPosts) {
		ObjectNode json = Json.newObject();
		json.put("type", "posts");
		json.put("hashtag", newPosts.hashtag());
		ArrayNode posts = json.putArray("posts");
		for (Post post : newPosts.posts()) {
			ObjectNode node = posts.addObject();
			node.put("id", post.id());
			node.put("displayName", post.author().displayName());
			node.put("acct", post.author().acct());
			node.put("createdAt", post.createdAt() == null ? null
					: post.createdAt().toString());
			node.put("language", post.language());
			node.put("content", post.content());
			node.put("url", post.url());
			node.put("visibility", post.visibility());
		}
		return json;
	}
}