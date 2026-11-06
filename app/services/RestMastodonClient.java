package services;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import javax.inject.Inject;

import com.typesafe.config.Config;

import models.Post;
import models.PostPage;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;
import play.mvc.Http;

/**
 * MastodonClient that reads posts from the Mastodon REST API
 * (GET /api/v1/timelines/tag/{hashtag}) using Play's asynchronous WSClient.
 * The server address and access token come from application.conf, which
 * reads them from the MASTODON_INSTANCE and MASTODON_ACCESS_TOKEN
 * environment variables, so no token is ever written in the code.
 * <p>
 * Results are returned one page at a time. The cursors for the older and
 * newer pages are read from the Link header of Mastodon's response.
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

	/**
	 * {@inheritDoc}
	 * <p>
	 * Requests up to {@value #REQUEST_LIMIT} posts. {@code maxId} and
	 * {@code minId} are sent to Mastodon as the {@code max_id} and
	 * {@code min_id} query parameters when present.
	 */
	@Override
	public CompletionStage<PostPage> fetchPostsByHashtag(String hashtag,
			Optional<String> maxId, Optional<String> minId) {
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
	 * Turns Mastodon's answer into a post page, or fails if Mastodon returned
	 * an error. The posts come from the JSON body; the older and newer cursors
	 * come from the Link header, which is missing when the page is empty.
	 *
	 * @param response the HTTP response from Mastodon
	 * @return the posts in the response, with the cursors for the older and
	 *         newer pages when Mastodon provides them
	 * @throws MastodonApiException if the status code is not 200
	 */
	private PostPage toPostPage(WSResponse response) {
		if (response.getStatus() != Http.Status.OK) {
			throw new MastodonApiException(response.getStatus());
		}
		List<Post> posts = StreamSupport
				.stream(response.asJson().spliterator(), false)
				.map(Post::fromJson).collect(Collectors.toList());

		String linkHeader = response.getSingleHeader("Link").orElse("");

		return new PostPage(posts, findCursor(OLDER_CURSOR, linkHeader),
				findCursor(NEWER_CURSOR, linkHeader));
	}

	/**
	 * Finds the older cursor in the Link header. Mastodon puts max_id only in
	 * the rel="next" link, so its rel does not need to be checked.
	 */
	private final Pattern OLDER_CURSOR = Pattern.compile("max_id=(\\d+)");

	/**
	 * Finds the newer cursor in the Link header. Mastodon puts min_id only in
	 * the rel="prev" link, so its rel does not need to be checked.
	 */
	private final Pattern NEWER_CURSOR = Pattern.compile("min_id=(\\d+)");

	/**
	 * Extracts a cursor id from Mastodon's Link header.
	 *
	 * @param pattern    the pattern for the cursor, with the id in group 1
	 * @param linkHeader the Link header, or an empty string if there was none
	 * @return the id, or empty if the header does not contain that cursor
	 */
	private Optional<String> findCursor(Pattern pattern, String linkHeader) {
		Matcher m = pattern.matcher(linkHeader);
		return m.find() ? Optional.of(m.group(1)) : Optional.empty();
	}
}