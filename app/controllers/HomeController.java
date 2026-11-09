package controllers;

import javax.inject.Inject;
import models.PostPage;
import models.Sentiment;
import play.mvc.*;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import services.MastodonApiException;
import services.SentimentAnalyzer;
import services.AuthorAnalyzer;
import models.Readability;
import services.SearchService;


/**
 * HomeController covering search functionality and error handling.
 *
 * @author Tahereh Bijani
 * @author Amr Abdalla
 * @author Maliheh Sharafi
 */
public class HomeController extends Controller {

	// This was added to connect to the SearchService
	private final SearchService searchService;
	private final SentimentAnalyzer sentimentAnalyzer;
	private final AuthorAnalyzer authorAnalyzer;


	/**
	 * Creates the controller. Play injects the services.
	 *
	 * @param searchService     service that fetches and caches posts
	 * @param sentimentAnalyzer service for sentiment analysis
	 * @param authorAnalyzer    service for author analysis
	 * @author Tahereh Bijani
	 * @author Amr Abdalla
	 */
	@Inject
	public HomeController(SearchService searchService, SentimentAnalyzer sentimentAnalyzer,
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
	 * and does sentiment analysis
	 *
	 * @param hashtag     raw hashtag query string from search input
	 * @param olderThanId if present, show the posts older than this id (Next page)
	 * @param newerThanId if present, show the posts newer than this id (Previous page)
	 * @return CompletionStage containing the rendered Result
	 * @author Tahereh Bijani
	 * @author Maliheh Sharafi
	 */
	public CompletionStage<Result> fetchHashtagTimeline(String hashtag,
			Optional<String> olderThanId, Optional<String> newerThanId) {
		return validateHashtag(hashtag)
				.map(CompletableFuture::completedFuture)
				.orElseGet(() -> {
					String tag = sanitizeHashtag(hashtag);
					return searchService.searchPosts(tag, olderThanId, newerThanId)
							.thenApply(page -> renderTimeline(tag, page, olderThanId, newerThanId))
							.exceptionally(this::handleApiError).toCompletableFuture();
				});
	}


	/**
	 * Shows the authors of one page of results for a hashtag, ranked by how
	 * many posts each one contributed. Uses the same cursors as the results
	 * page, so the page comes from the cache instead of a new API call.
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
		return validateHashtag(hashtag)
				.map(CompletableFuture::completedFuture)
				.orElseGet(() -> {
					String tag = sanitizeHashtag(hashtag);
					return searchService.searchPosts(tag, olderThanId, newerThanId)
							.thenApply(page -> ok(views.html.authors.render(tag,
									authorAnalyzer.rankAuthors(page.posts()),
									olderThanId, newerThanId)))
							.exceptionally(this::handleApiError).toCompletableFuture();
				});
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
	            .thenApply(found -> found
	                    .map(post -> ok(views.html.postDetails.render(tag, post,
	                            Readability.readingEase(post.getContent()),
	                            Readability.gradeLevel(post.getContent()))))
	                    .orElseGet(() -> notFound(views.html.error.render(
	                            Http.Status.NOT_FOUND, "Post not found."))))
	            .exceptionally(this::handleApiError);
	}


	/**
	 * Renders the results view with calculated sentiment or returns 404 if no posts exist.
	 *
	 * @param tag         sanitized hashtag
	 * @param page        the page of retrieved posts with its pagination cursors
	 * @param olderThanId the older-than cursor this page was loaded with, if any
	 * @param newerThanId the newer-than cursor this page was loaded with, if any
	 * @return 200 OK with results view, or 404 NOT FOUND if the page has no posts
	 * @author Maliheh Sharafi
	 * @author Amr Abdalla
	 */
	private Result renderTimeline(String tag, PostPage page,
			Optional<String> olderThanId, Optional<String> newerThanId) {
		if (page.posts().isEmpty()) {
			return notFound(views.html.error.render(
					Http.Status.NOT_FOUND,
					"No posts found for hashtag: #" + tag
			));
		}

		Sentiment sentiment = sentimentAnalyzer.analyzePosts(page.posts());
		return ok(views.html.results.render(tag, page, sentiment, olderThanId, newerThanId));
	}

	/**
	 * Translates exceptions caught during asynchronous pipeline execution into appropriate HTTP error results.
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

		return status(
				Http.Status.BAD_GATEWAY,
				views.html.error.render(
						Http.Status.BAD_GATEWAY,
						"Unable to retrieve posts from Mastodon. Please try again later."
				)
		);
	}

	/**
	 * Validates the hashtag input.
	 *
	 * @param hashtag raw hashtag input
	 * @return an Optional containing a badRequest Result if invalid, or empty if valid
	 * @author Maliheh Sharafi
	 */
	private Optional<Result> validateHashtag(String hashtag) {
		if (hashtag == null || hashtag.trim().isEmpty()) {
			return Optional.of(badRequest(views.html.error.render(
					Http.Status.BAD_REQUEST, "Hashtag query cannot be empty."
			)));
		}
		String clean = sanitizeHashtag(hashtag);
		if (!clean.matches("^[a-zA-Z0-9_]+$")) {
			return Optional.of(badRequest(views.html.error.render(
					Http.Status.BAD_REQUEST, "Invalid hashtag format. Only alphanumeric characters allowed."
			)));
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
