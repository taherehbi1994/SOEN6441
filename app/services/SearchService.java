package services;

import models.Post;
import models.PostPage;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Service layer of MAWA: the single entry point for getting posts.
 * <p>
 * Every page (search results and the individual analysis pages) asks this
 * service for posts instead of calling Mastodon directly. Posts are fetched one
 * page at a time through the MastodonClient and remembered per hashtag and
 * page; later requests for the same page reuse the remembered result, so
 * Mastodon is never queried twice for the same page of a hashtag (section
 * 5.3.7). If a request to Mastodon fails, it is not remembered, so the user can
 * simply try again later.
 * <p>
 * Each page carries cursors for the older and newer pages. The cached first
 * page is treated as the top of the timeline, so any page that reaches it has
 * no newer page.
 * <p>
 * Some of the part have been asked from Cursor
 *
 * @author Tahereh Bijani
 */

@Singleton
public class SearchService {

	/** Client used to fetch pages that are not cached yet. */
	private final MastodonClient mastodonClient;

	/** Pages already requested, keyed by hashtag and cursors. */
	private final Map<String, CompletionStage<PostPage>> cache = new ConcurrentHashMap<>();

	/**
	 * Creates the service. Play provides the MastodonClient implementation.
	 *
	 * @param mastodonClient the client used to fetch posts from Mastodon
	 */
	@Inject
	public SearchService(MastodonClient mastodonClient) {
		this.mastodonClient = mastodonClient;
	}

	/**
	 * Returns one page of posts for a hashtag, from the cache when possible.
	 * <p>
	 * At most one of the two cursors is normally present: {@code maxId} for the
	 * next (older) page, {@code minId} for the previous (newer) page, and
	 * neither for the first page. If the returned page reaches the top of the
	 * timeline (the newest post of the cached first page), its newer cursor is
	 * removed so no "Previous" link is offered.
	 *
	 * @param hashtag the hashtag, without the # sign
	 * @param maxId   if present, return the posts older than this id
	 * @param minId   if present, return the posts newer than this id
	 * @return the page of posts, newest first, with its pagination cursors,
	 *         once it is available
	 */
	public CompletionStage<PostPage> searchPosts(String hashtag,
			Optional<String> maxId, Optional<String> minId) {
		
		CompletionStage<PostPage> page = fetchCached(hashtag, maxId, minId);
		CompletionStage<PostPage> firstPage = fetchCached(hashtag,
				Optional.empty(), Optional.empty());
		return page.thenCombine(firstPage,
				(current, first) -> reachesTop(current, first)
						? withoutNewer(current)
						: current);
	}

	/**
	 * Returns the cached request for a page, or starts and caches a new one.
	 * A request that fails is removed from the cache so it can be retried.
	 *
	 * @param hashtag the hashtag, without the # sign
	 * @param maxId   if present, fetch the posts older than this id
	 * @param minId   if present, fetch the posts newer than this id
	 * @return the page of posts once it is available
	 */
	private CompletionStage<PostPage> fetchCached(String hashtag,
			Optional<String> maxId, Optional<String> minId) {
		String key = cacheKey(hashtag, maxId, minId);
		CompletionStage<PostPage> request = cache.computeIfAbsent(key,
				k -> mastodonClient.fetchPostsByHashtag(hashtag, maxId, minId));
		request.whenComplete((page, error) -> {
			if (error != null) {
				cache.remove(key, request);
			}
		});
		return request;
	}

	/**
	 * Checks whether a page reaches the top of the timeline.
	 *
	 * @param current the page being returned
	 * @param first   the cached first page of the same hashtag
	 * @return true if {@code current} contains the newest post of
	 *         {@code first}, or if the first page is empty
	 */
	private static boolean reachesTop(PostPage current, PostPage first) {
		if (first.posts().isEmpty()) {
			return true;
		}
		String topId = first.posts().get(0).getId();
		return current.posts().stream()
				.anyMatch(post -> post.getId().equals(topId));
	}

	/**
	 * Returns a copy of the page without its newer cursor.
	 *
	 * @param page the page to copy
	 * @return the same posts and older cursor, with no newer cursor
	 */
	private static PostPage withoutNewer(PostPage page) {
		return new PostPage(page.posts(), page.olderCursor(), Optional.empty());
	}

	/**
	 * Builds the cache key for one page of a hashtag. Hashtags are
	 * case-insensitive, so the key uses the lower-case form.
	 *
	 * @param hashtag the hashtag, without the # sign
	 * @param maxId   the older-than cursor, if any
	 * @param minId   the newer-than cursor, if any
	 * @return a key unique to this hashtag and page
	 */
	private String cacheKey(String hashtag, Optional<String> maxId,
			Optional<String> minId) {
		return hashtag.toLowerCase(Locale.ROOT) + "|max=" + maxId.orElse("")
				+ "|min=" + minId.orElse("");
	}
}