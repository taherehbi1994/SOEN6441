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

public class HomeController extends Controller {

	// =========================== Constants ===========================//
	private final int REQUEST_LIMIT =  40;

	private final WSClient ws;
	private final String instanceUrl;
	private final String accessToken;

	@Inject
	public HomeController(WSClient ws) {
		this.ws = ws;
		this.instanceUrl = System.getenv("MASTODON_INSTANCE");
		this.accessToken = System.getenv("MASTODON_ACCESS_TOKEN");
	}

	public Result index() {
		return ok(views.html.index.render());
	}

	public CompletionStage<Result> fetchHashtagTimeline(String hashtag) {
		String tag = hashtag.startsWith("#") ? hashtag.substring(1) : hashtag;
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
						return ok(views.html.results.render(tag, posts));
						//return ok(posts.stream().map(Post::toString)
								//.collect(Collectors.joining("\n\n")));
					} else {
						return badRequest("Failed to fetch data");
					}
				});
	}
}