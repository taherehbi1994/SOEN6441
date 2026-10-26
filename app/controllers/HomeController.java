package controllers;

import javax.inject.Inject;
import play.mvc.*;
import play.libs.ws.WSClient;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletionStage;
import com.fasterxml.jackson.databind.JsonNode;

public class HomeController extends Controller {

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

        return ws.url(url)
                .addHeader("Accept", "application/json")
                .addHeader("Authorization", "Bearer " + accessToken)
                .get()
                .thenApply(response -> {
                    if (response.getStatus() == Http.Status.OK) {
                        JsonNode json = response.asJson();
                        return ok(json);
                    } else {
                        return badRequest("Failed to fetch data");
                    }
                });
    }
}