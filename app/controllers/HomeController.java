package controllers;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BiFunction;

import javax.inject.Inject;

import models.PostPage;
import models.Readability;
import models.Sentiment;
import play.mvc.Controller;
import play.mvc.Http;
import play.mvc.Result;
import services.AuthorAnalyzer;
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

	/**
	 * Creates the controller. Play injects the services.
	 *
	 * @param searchService     service that fetches and caches posts
	 * @param sentimentAnalyzer service for sentiment analysis
	 * @param authorAnalyzer    service for author analysis
	 * @author Tahereh Bijani
	 * @author Amr Abdalla
	 * @author Maliheh Sharafi
	 */
	@Inject
	public HomeController(SearchService searchService,
			SentimentAnalyzer sentimentAnalyzer,
			AuthorAnalyzer authorAnalyzer) {
		this.searchService = searchService;
		this.sentimentAnalyzer = sentimentAnalyzer;
		this.authorAnalyzer = authorAnalyzer;
	}

	public Result index() {
		return ok(views.html.index.render());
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
		String tag = sanitizeHashtag(hashtag);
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
					String tag = sanitizeHashtag(hashtag);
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
		String clean = sanitizeHashtag(hashtag);
		if (!clean.matches("^[a-zA-Z0-9_]+$")) {
			return Optional.of(badRequest(views.html.error.render(
					Http.Status.BAD_REQUEST,
					"Invalid hashtag format. Only alphanumeric characters allowed.")));
		}
		return Optional.empty();
	}

	/**
	 * Strips leading/trailing whitespace and optional '#' symbol.
	 *
	 * @param hashtag raw hashtag input
	 * @return clean hashtag string
	 * @author Maliheh Sharafi
	 */
	private String sanitizeHashtag(String hashtag) {
		String trimmed = hashtag.trim();
		return trimmed.startsWith("#") ? trimmed.substring(1) : trimmed;
	}
}
