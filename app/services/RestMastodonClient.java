package services;

import com.typesafe.config.Config;
import models.Post;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;
import play.mvc.Http;

import javax.inject.Inject;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * MastodonClient that reads posts from the Mastodon REST API
 * (GET /api/v1/timelines/tag/{hashtag}) using Play's asynchronous WSClient.
 * The server address and access token come from application.conf, which
 * reads them from the MASTODON_INSTANCE and MASTODON_ACCESS_TOKEN
 * environment variables, so no token is ever written in the code.
 * <p>
 * GenAI disclosure: drafted with Claude and reviewed by the author.
 *
 * @author Tahereh Bijani
 */
public class RestMastodonClient implements MastodonClient {

    /** Maximum number of posts per request allowed by the Mastodon API. */
    private static final int REQUEST_LIMIT = 40;

    /** Play's HTTP client used to call Mastodon. */
    private final WSClient ws;

    /** Address of the Mastodon server, e.g. https://mastodon.social. */
    private final String instanceUrl;

    /** Access token of the team's Mastodon application. */
    private final String accessToken;

    /**
     * Creates the client. Play provides the WSClient and the configuration.
     *
     * @param ws     Play's HTTP client
     * @param config the application configuration
     */
    @Inject
    public RestMastodonClient(WSClient ws, Config config) {
        this.ws = ws;
        this.instanceUrl = config.getString("mastodon.instance");
        this.accessToken = config.hasPath("mastodon.token") ? config.getString("mastodon.token") : "";
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public CompletionStage<List<Post>> fetchPostsByHashtag(String hashtag, Optional<String> olderThanId) {
        WSRequest request = ws.url(instanceUrl + "/api/v1/timelines/tag/"
                        + URLEncoder.encode(hashtag, StandardCharsets.UTF_8))
                .addHeader("Accept", "application/json")
                .addHeader("Authorization", "Bearer " + accessToken)
                .addQueryParameter("limit", String.valueOf(REQUEST_LIMIT));
        if (olderThanId.isPresent()) {
            request = request.addQueryParameter("max_id", olderThanId.get());
        }
        return request.get().thenApply(this::toPosts);
    }

    /**
     * Turns Mastodon's answer into posts, or fails if Mastodon returned an error.
     *
     * @param response the HTTP response from Mastodon
     * @return the posts contained in the response
     * @throws MastodonApiException if the status code is not 200
     */
    private List<Post> toPosts(WSResponse response) {
        if (response.getStatus() != Http.Status.OK) {
            throw new MastodonApiException(response.getStatus());
        }
        return StreamSupport.stream(response.asJson().spliterator(), false)
                .map(Post::fromJson)
                .collect(Collectors.toList());
    }
}