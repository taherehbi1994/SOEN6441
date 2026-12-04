package controllers;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BiFunction;

import javax.inject.Inject;

import org.apache.pekko.actor.ActorSystem;
import org.apache.pekko.actor.typed.javadsl.Adapter;
import org.apache.pekko.stream.Materializer;
import org.apache.pekko.stream.javadsl.Flow;

import com.fasterxml.jackson.databind.JsonNode;

import actors.UserActor;
import models.PostPage;
import models.Readability;
import models.Sentiment;
import play.libs.streams.ActorFlow;
import play.mvc.Controller;
import play.mvc.Http;
import play.mvc.Result;
import play.mvc.WebSocket;
import services.AuthorAnalyzer;
import services.HashtagValidator;
import services.MastodonApiException;
import services.SearchService;
import services.SentimentAnalyzer;

/**
 * HomeController covering search functionality and error handling.
 *
 * @author Tahereh Bijani
 * @author Amr Abdalla
 * @author Maliheh Sharafi
 */
public class HomeController extends Controller {

	/** Fetches and caches pages of posts from Mastodon. */
	private final SearchService searchService;

	/** Works out the overall sentiment of a page of posts. */
	private final SentimentAnalyzer sentimentAnalyzer;

	/** Ranks the authors of a page of posts. */
	private final AuthorAnalyzer authorAnalyzer;

	/** Classic actor system, used to create one UserActor per WebSocket. */
	private final ActorSystem actorSystem;

	/** Runs the streams behind the WebSocket connections. */
	private final Materializer materializer;

	/**
	 * Creates the controller. Play injects the services.
	 *
	 * @param searchService     service that fetches and caches posts
	 * @param sentimentAnalyzer service for sentiment analysis
	 * @param authorAnalyzer    service for author analysis
	 * @param actorSystem       the application's (classic) actor system
	 * @param materializer      runs the WebSocket streams
	 * @author Tahereh Bijani
	 * @author Amr Abdalla
	 * @author Maliheh Sharafi
	 */
	@Inject
	public HomeController(SearchService searchService,
			SentimentAnalyzer sentimentAnalyzer, AuthorAnalyzer authorAnalyzer,
			ActorSystem actorSystem, Materializer materializer) {
		this.searchService = searchService;
		this.sentimentAnalyzer = sentimentAnalyzer;
		this.authorAnalyzer = authorAnalyzer;
		this.actorSystem = actorSystem;
		this.materializer = materializer;
	}

	public Result index() {
		return ok(views.html.index.render());
	}

	/**
	 * Opens the live-updates WebSocket. Each connection gets its own
	 * {@link UserActor}: the JSON messages from the browser are turned into
	 * {@link UserActor.Search} commands and sent to it, and whatever the actor
	 * sends to its {@code out} reference goes back to the browser. When the
	 * connection closes, the actor (and its fetchers) are stopped.
	 * <p>
	 * Play's {@link ActorFlow} creates classic actors, so the typed
	 * {@link UserActor} is wrapped with {@link Adapter#props} and the classic
	 * {@code out} reference is turned into a typed one with
	 * {@link Adapter#toTyped}.
	 *
	 * @return the WebSocket handler
	 * @author Amr Abdalla
	 */
	public WebSocket ws() {
		return WebSocket.Json.accept(request -> Flow.<JsonNode>create()
				.map(HomeController::toCommand)
				.via(ActorFlow.<UserActor.Command, JsonNode>actorRef(
						out -> Adapter.props(() -> UserActor
								.create(searchService, sentimentAnalyzer,
										authorAnalyzer, Adapter.toTyped(out))),
						actorSystem, materializer)));
	}

	/**
	 * Shows the live author ranking page for a hashtag. The page opens its own
	 * WebSocket (see {@link #ws()}), so it gets its own {@link UserActor},
	 * whose {@link actors.AuthorAnalyzerActor} ranks the authors of the posts
	 * of the search as they arrive.
	 *
	 * @param hashtag raw hashtag input
	 * @return 200 OK with the page, or 400 BAD REQUEST if the hashtag is empty
	 *         or invalid
	 * @author Amr Abdalla
	 */
	public Result liveAuthors(String hashtag) {
		return validateHashtag(hashtag).orElseGet(() -> ok(views.html.liveAuthors
				.render(HashtagValidator.sanitize(hashtag))));
	}

	/**
	 * Turns a message from the browser, such as {@code {"hashtag":"java"}},
	 * into a {@link UserActor.Search}. A missing hashtag becomes an empty one,
	 * which the user actor rejects with an error message.
	 *
	 * @param json the message from the browser
	 * @return the command for the user actor
	 * @author Amr Abdalla
	 */
	static UserActor.Command toCommand(JsonNode json) {
		return new UserActor.Search(json.path("hashtag").asText());
	}

	/**
	 * Fetches one page of the Mastodon timeline for a hashtag, performs search
	 * and does sentiment analysis.
	 *
	 * @param hashtag     raw hashtag query string from search input
	 * @param olderThanId if present, show the posts older than this id (Next
	 *                    page)
	 * @param newerThanId if present, show the posts newer than this id
	 *                    (Previous page)
	 * @return CompletionStage containing the rendered Result
	 * @author Tahereh Bijani
	 * @author Amr Abdalla
	 * @author Maliheh Sharafi
	 */
	public CompletionStage<Result> fetchHashtagTimeline(String hashtag,
			Optional<String> olderThanId, Optional<String> newerThanId) {
		return withPage(hashtag, olderThanId, newerThanId, (tag,
				page) -> renderTimeline(tag, page, olderThanId, newerThanId));
	}

	/**
	 * Shows the authors of one page of results for a hashtag, ranked by how
	 * many posts each one contributed.
	 * 
	 * @param hashtag     raw hashtag query string
	 * @param olderThanId the older-than cursor of the results page, if any
	 * @param newerThanId the newer-than cursor of the results page, if any
	 * @return CompletionStage containing the rendered author ranking, or an
	 *         error page
	 * @author Amr Abdalla
	 */
	public CompletionStage<Result> authorStats(String hashtag,
			Optional<String> olderThanId, Optional<String> newerThanId) {
		return withPage(hashtag, olderThanId, newerThanId,
				(tag, page) -> ok(views.html.authors.render(tag,
						authorAnalyzer.rankAuthors(page.posts()), olderThanId,
						newerThanId)));
	}

	/**
	 * Shows one post with its readability scores.
	 *
	 * @param hashtag the hashtag the post was found under
	 * @param id      the id of the post
	 * @return 200 OK with the post details, or 404 NOT FOUND if the post cannot
	 *         be found
	 * @author Tahereh Bijani
	 */
	public CompletionStage<Result> postDetails(String hashtag, String id) {
		String tag = HashtagValidator.sanitize(hashtag);
		return searchService.findPost(tag, id)
				.thenApply(
						found -> found
								.map(post -> ok(views.html.postDetails.render(
										tag, post,
										Readability.readingEase(post.content()),
										Readability
												.gradeLevel(post.content()))))
								.orElseGet(() -> notFound(views.html.error
										.render(Http.Status.NOT_FOUND,
												"Post not found."))))
				.exceptionally(this::handleApiError);
	}

	/**
	 * Validates the hashtag, loads its page of posts (from the cache when
	 * possible) and renders it with the given function.
	 *
	 * @param hashtag     raw hashtag input
	 * @param olderThanId the older-than cursor, if any
	 * @param newerThanId the newer-than cursor, if any
	 * @param render      turns the sanitized tag and the page into a Result
	 * @return the rendered Result, or an error page
	 * @author Amr Abdalla
	 */
	private CompletionStage<Result> withPage(String hashtag,
			Optional<String> olderThanId, Optional<String> newerThanId,
			BiFunction<String, PostPage, Result> render) {
		return validateHashtag(hashtag).map(CompletableFuture::completedFuture)
				.orElseGet(() -> {
					String tag = HashtagValidator.sanitize(hashtag);
					return searchService
							.searchPosts(tag, olderThanId, newerThanId)
							.thenApply(page -> render.apply(tag, page))
							.exceptionally(this::handleApiError)
							.toCompletableFuture();
				});
	}

	/**
	 * Renders the results view with calculated sentiment or returns 404 if no
	 * posts exist.
	 *
	 * @param tag         sanitized hashtag
	 * @param page        the page of retrieved posts with its pagination
	 *                    cursors
	 * @param olderThanId the older-than cursor this page was loaded with, if
	 *                    any
	 * @param newerThanId the newer-than cursor this page was loaded with, if
	 *                    any
	 * @return 200 OK with results view, or 404 NOT FOUND if the page has no
	 *         posts
	 * @author Maliheh Sharafi
	 */
	private Result renderTimeline(String tag, PostPage page,
			Optional<String> olderThanId, Optional<String> newerThanId) {
		if (page.posts().isEmpty()) {
			return notFound(views.html.error.render(Http.Status.NOT_FOUND,
					"No posts found for hashtag: #" + tag));
		}

		Sentiment sentiment = sentimentAnalyzer.analyzePosts(page.posts());
		java.util.Map<String, Sentiment> postSentiments = sentimentAnalyzer
				.analyzePostsById(page.posts());
		return ok(views.html.results.render(tag, page, sentiment,
				postSentiments, olderThanId, newerThanId));
	}

	/**
	 * Translates exceptions caught during asynchronous pipeline execution into
	 * appropriate HTTP error results.
	 *
	 * @param error throwable thrown during retrieval or processing
	 * @return HTTP error Result
	 * @author Maliheh Sharafi
	 */
	private Result handleApiError(Throwable error) {
		Throwable cause = error.getCause() != null ? error.getCause() : error;

		if (cause instanceof MastodonApiException apiEx) {
			int code = apiEx.getStatus();
			String message = (code == Http.Status.UNAUTHORIZED)
					? "Mastodon authentication failed. Please verify access token."
					: "Mastodon API returned error: " + apiEx.getMessage();
			return status(code, views.html.error.render(code, message));
		}

		return status(Http.Status.BAD_GATEWAY, views.html.error.render(
				Http.Status.BAD_GATEWAY,
				"Unable to retrieve posts from Mastodon. Please try again later."));
	}

	/**
	 * Validates the hashtag input.
	 *
	 * @param hashtag raw hashtag input
	 * @return an Optional containing a badRequest Result if invalid, or empty
	 *         if valid
	 * @author Maliheh Sharafi
	 */
	private Optional<Result> validateHashtag(String hashtag) {
		if (hashtag == null || hashtag.trim().isEmpty()) {
			return Optional.of(
					badRequest(views.html.error.render(Http.Status.BAD_REQUEST,
							"Hashtag query cannot be empty.")));
		}
		if (!HashtagValidator.isValid(HashtagValidator.sanitize(hashtag))) {
			return Optional.of(badRequest(views.html.error.render(
					Http.Status.BAD_REQUEST,
					"Invalid hashtag format. Only alphanumeric characters allowed.")));
		}
		return Optional.empty();
	}
}
