package services;

import com.typesafe.config.Config;
import models.Post;
import models.PostPage;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;
import play.mvc.Http;

import javax.inject.Inject;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * MastodonClient that reads posts from the Mastodon REST API (GET
 * /api/v1/timelines/tag/{hashtag}) using Play's asynchronous WSClient. The
 * server address and access token come from application.conf, which reads them
 * from the MASTODON_INSTANCE and MASTODON_ACCESS_TOKEN environment variables,
 * so no token is ever written in the code.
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
		this.accessToken = config.hasPath("mastodon.token")
				? config.getString("mastodon.token")
				: "";
	}

	@Override
	public CompletionStage<PostPage> fetchPostsByHashtag(String hashtag, Optional<String> maxId, Optional<String> minId) {
		WSRequest request = ws
				.url(instanceUrl + "/api/v1/timelines/tag/"
						+ URLEncoder.encode(hashtag, StandardCharsets.UTF_8))
				.addHeader("Accept", "application/json")
				.addHeader("Authorization", "Bearer " + accessToken)
				.addQueryParameter("limit", String.valueOf(REQUEST_LIMIT));
		
	    if (maxId.isPresent()) {
	        request = request.addQueryParameter("max_id", maxId.get());
	    }
	    if (minId.isPresent()) {
	        request = request.addQueryParameter("min_id", minId.get());
	    }
		
	    return request.get().thenApply(this::toPostPage);
	}

	/**
	 * Turns Mastodon's answer into posts, or fails if Mastodon returned an
	 * error.
	 *
	 * @param response the HTTP response from Mastodon
	 * @return the posts contained in the response
	 * @throws MastodonApiException if the status code is not 200
	 */
	private PostPage toPostPage(WSResponse response) {
		if (response.getStatus() != Http.Status.OK) {
			throw new MastodonApiException(response.getStatus());
		}
		List<Post> posts = StreamSupport
				.stream(response.asJson().spliterator(), false)
				.map(Post::fromJson).collect(Collectors.toList());
		Map<String, String> links = parseLinkHeader(
				response.getSingleHeader("Link").orElse(""));
		Optional<String> older = Optional.ofNullable(links.get("next"))
				.flatMap(url -> queryParam(url, "max_id"));
		Optional<String> newer = Optional.ofNullable(links.get("prev"))
				.flatMap(url -> queryParam(url, "min_id")
						.or(() -> queryParam(url, "since_id")));

		return new PostPage(posts, older, newer);
	}

	private static Optional<String> queryParam(String url, String name) {
	    String query = URI.create(url).getRawQuery();
	    if (query == null) {
	        return Optional.empty();
	    }
	    for (String pair : query.split("&")) {
	        int eq = pair.indexOf('=');
	        if (eq > 0 && pair.substring(0, eq).equals(name)) {
	            return Optional.of(URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
	        }
	    }
	    return Optional.empty();
	}
	
	private static final Pattern LINK_PATTERN = Pattern
			.compile("<([^>]+)>\\s*;\\s*rel=\"([^\"]+)\"");

	private static Map<String, String> parseLinkHeader(String header) {
		Map<String, String> links = new HashMap<>();
		Matcher m = LINK_PATTERN.matcher(header);
		while (m.find()) {
			links.put(m.group(2), m.group(1));
		}
		return links;
	}

}