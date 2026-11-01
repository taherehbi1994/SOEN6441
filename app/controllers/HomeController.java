package controllers;

import javax.inject.Inject;
import models.Sentiment;
import play.mvc.*;
import play.libs.ws.WSClient;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;

import models.Post;
import services.SentimentAnalyzer;

import services.MastodonClient;
import java.util.Optional;

import services.SearchService;


/**
 * HomeController covering search functionality and error handling.
 *
 * @author Tahereh Bijani (initial setup)
 * @author Amr Abdalla (initial setup)
 * @author Maliheh Sharafi (error handling and sentiment analysis)
 */
public class HomeController extends Controller {

	// This was added to connect to the SearchService
	private final SearchService searchService;
	private final SentimentAnalyzer sentimentAnalyzer;


	@Inject
	public HomeController(WSClient ws, SentimentAnalyzer sentimentAnalyzer) {
		this.ws = ws;
        this.sentimentAnalyzer = sentimentAnalyzer;
        this.instanceUrl = System.getenv("MASTODON_INSTANCE");
		this.accessToken = System.getenv("MASTODON_ACCESS_TOKEN");
	public HomeController(SearchService searchService) {
		this.searchService = searchService;
	}

	public Result index() {
		return ok(views.html.index.render());
	}


	/**
	 * Fetches the Mastodon timeline for a given hashtag, performs sentiment analysis
	 * on the retrieved posts using Java Streams, and renders the results page.
	 *
	 * @param hashtag raw hashtag query string from search input
	 * @return CompletionStage containing the rendered Result
	 * @author Maliheh Sharafi
	 */
	public CompletionStage<Result> fetchHashtagTimeline(String hashtag) {

		Optional<Result> validationError = validateHashtag(hashtag);
		if (validationError.isPresent()) {
			return CompletableFuture.completedFuture(validationError.get());
		}

		String tag = sanitizeHashtag(hashtag);
		String url = instanceUrl + "/api/v1/timelines/tag/"
				+ URLEncoder.encode(tag, StandardCharsets.UTF_8);

		return ws.url(url).addHeader("Accept", "application/json")
				.addHeader("Authorization", "Bearer " + accessToken)
				.addQueryParameter("limit", String.valueOf(REQUEST_LIMIT)).get()
				.thenApply(response -> {
					if (response.getStatus() == Http.Status.OK) {
						List<Post> posts = new ArrayList<>();
						for (JsonNode status : response.asJson()) {
							posts.add(Post.fromJson(status));
						}

						// Handle no posts returned
						if (posts.isEmpty()) {
							return notFound(views.html.error.render(Http.Status.NOT_FOUND, "No posts found for hashtag: #" + tag));
						}

						// Extract post contents using Java Streams API
						List<String> contents = posts.stream()
								.map(Post::getContent)
								.toList();

						// Calculate overall timeline sentiment
						Sentiment overallSentiment = sentimentAnalyzer.analyzeTimeline(contents);

						return ok(views.html.results.render(tag, posts, overallSentiment));
					} else if (response.getStatus() == Http.Status.UNAUTHORIZED) {
						return unauthorized(views.html.error.render(Http.Status.UNAUTHORIZED, "Mastodon authentication failed. Please verify access token."));
					} else {
						return status(response.getStatus(), views.html.error.render(response.getStatus(), "Mastodon API returned error: " + response.getStatusText()));
					}
				})
				.exceptionally(throwable -> {
					return status(Http.Status.BAD_GATEWAY, views.html.error.render(Http.Status.BAD_GATEWAY, "Unable to retrieve posts from Mastodon. Please try again later."));
				});
		String tag = hashtag.startsWith("#") ? hashtag.substring(1) : hashtag;
		return searchService.searchPosts(tag, Optional.empty())
				.thenApply(posts -> ok(views.html.results.render(tag, posts)))
				.exceptionally(error -> badRequest("Failed to fetch data"));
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
			return Optional.of(badRequest(views.html.error.render(Http.Status.BAD_REQUEST, "Hashtag query cannot be empty.")));
		}

		String tag = sanitizeHashtag(hashtag);
		if (!tag.matches("^[a-zA-Z0-9_]+$")) {
			return Optional.of(badRequest(views.html.error.render(Http.Status.BAD_REQUEST, "Invalid hashtag format. Only letters, numbers, and underscores are allowed.")));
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