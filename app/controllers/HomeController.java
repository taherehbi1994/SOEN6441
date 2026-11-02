package controllers;

import java.util.Optional;
import java.util.concurrent.CompletionStage;

import javax.inject.Inject;

import play.mvc.Controller;
import play.mvc.Result;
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

	public CompletionStage<Result> fetchHashtagTimeline(String hashtag, Optional<String> maxId, Optional<String> minId) {
	    String tag = hashtag.startsWith("#") ? hashtag.substring(1) : hashtag;
	    return searchService.searchPosts(tag, maxId, minId)
	            .thenApply(postPage -> ok(views.html.results.render(tag, postPage)))
	            .exceptionally(error -> badRequest("Failed to fetch data"));
	}	
}