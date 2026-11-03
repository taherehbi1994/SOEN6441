package controllers;

import javax.inject.Inject;
import play.mvc.*;
import play.libs.ws.WSClient;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;

import models.Post;
import services.MastodonClient;
import java.util.Optional;

import services.SearchService;


public class HomeController extends Controller {

	// This was added to connect to the SearchService
	private final SearchService searchService;

	@Inject
	public HomeController(SearchService searchService) {
		this.searchService = searchService;
	}

	public Result index() {
		return ok(views.html.index.render());
	}

	public CompletionStage<Result> fetchHashtagTimeline(String hashtag) {
		String tag = hashtag.startsWith("#") ? hashtag.substring(1) : hashtag;
		return searchService.searchPosts(tag, Optional.empty())
				.thenApply(posts -> ok(views.html.results.render(tag, posts)))
				.exceptionally(error -> badRequest("Failed to fetch data"));
	}
}