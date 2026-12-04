package actors;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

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
import models.Account;
import models.Post;
import models.Sentiment;
import play.libs.Json;
import services.AuthorAnalyzer;
import services.HashtagValidator;
import services.SearchService;
import services.SentimentAnalyzer;

/**
 * Pekko actor for one user: one instance per WebSocket connection (that is,
 * per browser tab). It is the root of that user's actor tree and coordinates
 * the live search:
 * <ul>
 * <li>it keeps the user's search history;</li>
 * <li>for each search it spawns a {@link HashtagFetcherActor}, supervised with
 * the strategy of {@link SupervisorActor#superviseChild(Behavior)}, and stops
 * the fetcher of the previous search;</li>
 * <li>it sends the posts found to the browser as JSON, without duplicates and
 * without the results of older searches;</li>
 * <li>after each update it asks its analysis actors ({@link ReadabilityActor},
 * {@link SentimentActor}, {@link AuthorAnalyzerActor}) to analyse the posts of
 * the current search, and sends their results to the browser.</li>
 * </ul>
 * When the WebSocket closes, Play stops this actor, which stops all of its
 * children.
 *
 * @author Amr Abdalla
 */
public final class UserActor extends AbstractBehavior<UserActor.Command> {

	/** How long to wait for an analysis actor before giving up on a result. */
	static final Duration ANALYSIS_TIMEOUT = Duration.ofSeconds(5);

	/** Message sent to the browser when a fetcher has given up. */
	static final String UNAVAILABLE = "Mastodon is unavailable, so live updates "
			+ "stopped. Please search again later.";

	/**
	 * All messages this actor can receive.
	 *
	 * @author Amr Abdalla
	 */
	public interface Command {
	}

	/**
	 * From the browser: start following a hashtag.
	 *
	 * @param hashtag the hashtag as typed by the user
	 * @author Amr Abdalla
	 */
	public record Search(String hashtag) implements Command {
	}

	/**
	 * A {@link NewPosts} from a fetcher, wrapped by the message adapter.
	 * Package-private so tests can simulate a fetcher's answer.
	 *
	 * @param response the posts from the fetcher
	 * @author Amr Abdalla
	 */
	record WrappedNewPosts(NewPosts response) implements Command {
	}

	/**
	 * Sent by death watch when a fetcher has stopped. A fetcher stops either
	 * because a new search replaced it, or because its supervisor gave up
	 * restarting it after repeated failures.
	 *
	 * @param fetcher the fetcher that stopped
	 * @author Amr Abdalla
	 */
	record FetcherStopped(ActorRef<HashtagFetcherActor.Command> fetcher)
			implements Command {
	}

	/**
	 * The result of an analysis actor, already turned into the JSON for the
	 * browser, or empty if the analysis did not answer in time.
	 *
	 * @param search the number of the search the analysis was asked for
	 * @param json   the message for the browser (without its hashtag, which
	 *               is added when it is sent), if any
	 * @author Amr Abdalla
	 */
	record AnalysisResult(int search, Optional<ObjectNode> json)
			implements Command {
	}

	/**
	 * Creates the behavior of a user actor with the given analysis services.
	 *
	 * @param searchService     the service the fetchers use to ask Mastodon
	 * @param sentimentAnalyzer the analysis used by the sentiment actor
	 * @param authorAnalyzer    the analysis used by the author analysis actor
	 * @param out               the WebSocket to the browser
	 * @return the behavior to spawn
	 * @author Amr Abdalla
	 */
	public static Behavior<Command> create(SearchService searchService,
			SentimentAnalyzer sentimentAnalyzer, AuthorAnalyzer authorAnalyzer,
			ActorRef<JsonNode> out) {
		return Behaviors.setup(context -> new UserActor(context, searchService,
				sentimentAnalyzer, authorAnalyzer, out));
	}

	/**
	 * Creates the behavior of a user actor with new analysis services. The
	 * analyses keep no state, so new instances behave like the injected ones.
	 *
	 * @param searchService the service the fetchers use to ask Mastodon
	 * @param out           the WebSocket to the browser
	 * @return the behavior to spawn
	 * @author Amr Abdalla
	 */
	public static Behavior<Command> create(SearchService searchService,
			ActorRef<JsonNode> out) {
		return create(searchService, new SentimentAnalyzer(),
				new AuthorAnalyzer(), out);
	}

	/** The service the fetchers use to ask Mastodon. */
	private final SearchService searchService;

	/** The WebSocket to the browser. */
	private final ActorRef<JsonNode> out;

	/** Receives the NewPosts of the fetchers and wraps them for this actor. */
	private final ActorRef<NewPosts> newPostsAdapter;

	/** Computes the average readability of the posts. */
	private final ActorRef<ReadabilityActor.Command> readabilityActor;

	/** Computes the overall and per-post sentiment of the posts. */
	private final ActorRef<SentimentActor.Command> sentimentActor;

	/** Ranks the authors of the posts. */
	private final ActorRef<AuthorAnalyzerActor.Command> authorActor;

	/** The user's searches, newest first. */
	private final Deque<String> searchHistory = new ArrayDeque<>();

	/** The posts of the current search, by id, in the order they arrived. */
	private final Map<String, Post> currentPosts = new LinkedHashMap<>();

	/** The fetcher of the current search; null before the first search. */
	private ActorRef<HashtagFetcherActor.Command> currentFetcher;

	/** The current hashtag; null before the first search. */
	private String currentHashtag;

	/**
	 * Number of the current search. Gives each fetcher a unique name and lets
	 * results of older searches be recognised.
	 */
	private int searchCount;

	/** True until the first answer of the current search has been sent. */
	private boolean waitingForFirstAnswer;

	/**
	 * Creates the actor and its analysis children.
	 *
	 * @param context           the actor context given by Pekko
	 * @param searchService     the service the fetchers use to ask Mastodon
	 * @param sentimentAnalyzer the analysis used by the sentiment actor
	 * @param authorAnalyzer    the analysis used by the author analysis actor
	 * @param out               the WebSocket to the browser
	 * @author Amr Abdalla
	 */
	private UserActor(ActorContext<Command> context, SearchService searchService,
			SentimentAnalyzer sentimentAnalyzer, AuthorAnalyzer authorAnalyzer,
			ActorRef<JsonNode> out) {
		super(context);
		this.searchService = searchService;
		this.out = out;
		this.newPostsAdapter = context.messageAdapter(NewPosts.class,
				WrappedNewPosts::new);
		this.readabilityActor = context.spawn(
				SupervisorActor.superviseChild(ReadabilityActor.create()),
				"readability");
		this.sentimentActor = context.spawn(
				SupervisorActor.superviseChild(
						SentimentActor.create(sentimentAnalyzer)),
				"sentiment");
		this.authorActor = context.spawn(
				SupervisorActor.superviseChild(
						AuthorAnalyzerActor.create(authorAnalyzer)),
				"authors");
	}

	/**
	 * Says which method handles each message type.
	 *
	 * @return the message handlers
	 * @author Amr Abdalla
	 */
	@Override
	public Receive<Command> createReceive() {
		return newReceiveBuilder().onMessage(Search.class, this::onSearch)
				.onMessage(WrappedNewPosts.class, this::onNewPosts)
				.onMessage(FetcherStopped.class, this::onFetcherStopped)
				.onMessage(AnalysisResult.class, this::onAnalysisResult)
				.onSignal(PostStop.class, signal -> onPostStop()).build();
	}

	/**
	 * Starts following a new hashtag: validates it, adds it to the history,
	 * stops the fetcher of the previous search and spawns a new, supervised
	 * one, which the actor watches.
	 *
	 * @param message the search sent by the browser
	 * @return the same behavior
	 * @author Amr Abdalla
	 */
	private Behavior<Command> onSearch(Search message) {
		String tag = HashtagValidator.sanitize(message.hashtag());
		if (!HashtagValidator.isValid(tag)) {
			out.tell(error(
					"Invalid hashtag format. Only alphanumeric characters allowed."));
			return this;
		}

		searchHistory.addFirst(tag);
		if (currentFetcher != null) {
			getContext().stop(currentFetcher);
		}

		searchCount++;
		currentFetcher = getContext().spawn(
				SupervisorActor.superviseChild(HashtagFetcherActor
						.create(searchService, tag, newPostsAdapter)),
				"fetcher-" + tag + "-" + searchCount);
		getContext().watchWith(currentFetcher,
				new FetcherStopped(currentFetcher));

		currentHashtag = tag;
		currentPosts.clear();
		waitingForFirstAnswer = true;
		return this;
	}

	/**
	 * Sends the new posts of the current search to the browser, then asks for
	 * the analysis of all its posts. Posts of an older search are dropped (a
	 * fetcher that was just stopped may still have sent one last answer), and
	 * so are posts already sent (a restarted fetcher sends the latest posts
	 * again). The first answer of a search is always sent, even when empty, so
	 * the page can say that nothing was found.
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
		List<Post> fresh = newPosts.posts().stream()
				.filter(post -> !currentPosts.containsKey(post.id()))
				.collect(Collectors.toList());
		if (fresh.isEmpty() && !waitingForFirstAnswer) {
			return this;
		}
		waitingForFirstAnswer = false;
		fresh.forEach(post -> currentPosts.put(post.id(), post));
		out.tell(toJson(new NewPosts(currentHashtag, fresh)));
		if (!currentPosts.isEmpty()) {
			requestAnalysis();
		}
		return this;
	}

	/**
	 * Asks the three analysis actors to analyse the posts of the current
	 * search. Each answer comes back as an {@link AnalysisResult} tagged with
	 * the number of the search, so answers that arrive after a new search are
	 * dropped. The actor never waits for the answers.
	 *
	 * @author Amr Abdalla
	 */
	private void requestAnalysis() {
		int search = searchCount;
		List<Post> posts = new ArrayList<>(currentPosts.values());

		getContext().ask(ReadabilityActor.AverageScores.class,
				readabilityActor, ANALYSIS_TIMEOUT,
				replyTo -> new ReadabilityActor.ComputeAverage(posts, replyTo),
				(scores, failure) -> new AnalysisResult(search,
						Optional.ofNullable(scores).map(UserActor::toJson)));

		getContext().ask(SentimentActor.SentimentResult.class, sentimentActor,
				ANALYSIS_TIMEOUT,
				replyTo -> new SentimentActor.AnalyzePostsRequest(posts, replyTo),
				(result, failure) -> new AnalysisResult(search,
						Optional.ofNullable(result).map(UserActor::toJson)));

		getContext().ask(AuthorAnalyzerActor.AuthorRanking.class, authorActor,
				ANALYSIS_TIMEOUT,
				replyTo -> new AuthorAnalyzerActor.RankAuthors(search, posts,
						replyTo),
				(ranking, failure) -> new AnalysisResult(search,
						Optional.ofNullable(ranking).map(UserActor::toJson)));
	}

	/**
	 * Sends an analysis result to the browser, unless it belongs to an older
	 * search or the analysis did not answer.
	 *
	 * @param message the result
	 * @return the same behavior
	 * @author Amr Abdalla
	 */
	private Behavior<Command> onAnalysisResult(AnalysisResult message) {
		if (message.search() == searchCount) {
			message.json().ifPresent(
					json -> out.tell(json.put("hashtag", currentHashtag)));
		}
		return this;
	}

	/**
	 * A fetcher has stopped. If it is the fetcher of the current search, its
	 * supervisor gave up restarting it, so the user is told that live updates
	 * stopped. Fetchers stopped by a new search are ignored.
	 *
	 * @param message the fetcher that stopped
	 * @return the same behavior
	 * @author Amr Abdalla
	 */
	private Behavior<Command> onFetcherStopped(FetcherStopped message) {
		if (message.fetcher().equals(currentFetcher)) {
			currentFetcher = null;
			out.tell(error(UNAVAILABLE).put("live", false));
		}
		return this;
	}

	/**
	 * Called when the actor stops, for example when the user closes the tab and
	 * the WebSocket closes. Its children are stopped automatically before this
	 * runs.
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
	 * Builds an error message for the browser.
	 *
	 * @param message the text to show
	 * @return {@code {"type":"error","message":...}}
	 * @author Amr Abdalla
	 */
	private static ObjectNode error(String message) {
		return Json.newObject().put("type", "error").put("message", message);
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

	/**
	 * Turns average readability scores into the JSON sent to the browser:
	 * {@code {"type":"readability","readingEase":...,"gradeLevel":...}}.
	 *
	 * @param scores the average scores
	 * @return the JSON message for the browser
	 * @author Amr Abdalla
	 */
	static ObjectNode toJson(ReadabilityActor.AverageScores scores) {
		return Json.newObject().put("type", "readability")
				.put("readingEase", scores.readingEase())
				.put("gradeLevel", scores.gradeLevel());
	}

	/**
	 * Turns a sentiment result into the JSON sent to the browser: the overall
	 * sentiment, and the sentiment of each post by post id.
	 *
	 * @param result the sentiment result
	 * @return the JSON message for the browser
	 * @author Amr Abdalla
	 */
	static ObjectNode toJson(SentimentActor.SentimentResult result) {
		ObjectNode json = Json.newObject();
		json.put("type", "sentiment");
		json.set("overall", toJson(result.overallSentiment()));
		ObjectNode posts = json.putObject("posts");
		result.postSentiments()
				.forEach((id, sentiment) -> posts.set(id, toJson(sentiment)));
		return json;
	}

	/**
	 * Turns a sentiment into JSON with what the page needs to show it.
	 *
	 * @param sentiment the sentiment
	 * @return {@code {"label":...,"emoticon":...,"emoji":...,"color":...}}
	 * @author Amr Abdalla
	 */
	static ObjectNode toJson(Sentiment sentiment) {
		return Json.newObject().put("label", sentiment.getLabel())
				.put("emoticon", sentiment.getEmoticon())
				.put("emoji", sentiment.getEmoji())
				.put("color", sentiment.getColor());
	}

	/**
	 * Turns an author ranking into the JSON sent to the browser, in ranking
	 * order. The authors with the most posts are marked as top contributors.
	 *
	 * @param ranking the ranking
	 * @return {@code {"type":"authors","authors":[{"displayName","acct","posts","top"}]}}
	 * @author Amr Abdalla
	 */
	static ObjectNode toJson(AuthorAnalyzerActor.AuthorRanking ranking) {
		ObjectNode json = Json.newObject();
		json.put("type", "authors");
		ArrayNode authors = json.putArray("authors");
		long topCount = ranking.ranking().values().stream()
				.mapToLong(Long::longValue).max().orElse(0);
		for (Map.Entry<Account, Long> entry : ranking.ranking().entrySet()) {
			authors.addObject().put("displayName", entry.getKey().displayName())
					.put("acct", entry.getKey().acct())
					.put("posts", entry.getValue())
					.put("top", entry.getValue() == topCount);
		}
		return json;
	}
}
