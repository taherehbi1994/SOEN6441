package services;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;

import javax.inject.Inject;
import javax.inject.Singleton;

import models.Post;
import models.PostPage;
import java.util.List;


/**
 * The Service layer of MAWA: the single entry point for getting posts.
 * 
 * Some of the part have been asked from Cursor
 *
 * @author Tahereh Bijani
 * 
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
	 * @param hashtag     the hashtag, without the # sign
	 * @param olderThanId if present, return the posts older than this id
	 * @param newerThanId if present, return the posts newer than this id
	 * @return the page of posts, newest first, with its pagination cursors,
	 *         once it is available
	 * @author Tahereh Bijani
	 */
	public CompletionStage<PostPage> searchPosts(String hashtag,
			Optional<String> olderThanId, Optional<String> newerThanId) {

		CompletionStage<PostPage> page = fetchCached(hashtag, olderThanId,
				newerThanId);
		CompletionStage<PostPage> firstPage = fetchCached(hashtag,
				Optional.empty(), Optional.empty());
		return page.thenCombine(firstPage,
				(current, first) -> reachesTop(current, first)
						? withoutNewer(current)
						: current);
	}

	/**
	 * Finds a post of a hashtag. Looks through every page of that hashtag that
	 * has already been loaded; if the post is not there (for example after a
	 * restart), falls back to the first page.
	 *
	 * @param hashtag the hashtag, without the # sign
	 * @param id      the id of the post
	 * @return the post, or empty if it cannot be found
	 * @author Amr
	 */
	public CompletionStage<Optional<Post>> findPost(String hashtag, String id) {
		String prefix = hashtag.toLowerCase(Locale.ROOT) + "|";
		Optional<Post> cached = cache.entrySet().stream()
				.filter(entry -> entry.getKey().startsWith(prefix))
				.map(entry -> entry.getValue().toCompletableFuture())
				.filter(future -> future.isDone()
						&& !future.isCompletedExceptionally())
				.flatMap(future -> future.join().posts().stream())
				.filter(post -> post.id().equals(id)).findFirst();
		if (cached.isPresent()) {
			return CompletableFuture.completedFuture(cached);
		}
		return searchPosts(hashtag, Optional.empty(), Optional.empty())
				.thenApply(page -> page.posts().stream()
						.filter(post -> post.id().equals(id)).findFirst());
	}

	/**
	 * Checks whether a page reaches the top of the timeline.
	 *
	 * @param current the page being returned
	 * @param first   the cached first page of the same hashtag
	 * @return true if {@code current} contains the newest post of
	 *         {@code first}, or if the first page is empty
	 * @author Amr
	 */
	private static boolean reachesTop(PostPage current, PostPage first) {
		if (first.posts().isEmpty()) {
			return true;
		}
		String topId = first.posts().get(0).id();
		return current.posts().stream()
				.anyMatch(post -> post.id().equals(topId));
	}

	/**
	 * Returns a copy of the page without its newer cursor.
	 *
	 * @param page the page to copy
	 * @return the same posts and older cursor, with no newer cursor
	 * @author Amr
	 */
	private static PostPage withoutNewer(PostPage page) {
		return new PostPage(page.posts(), page.olderCursor(), Optional.empty());
	}

	/**
	 * Returns the cached request for a page, or starts and caches a new one. A
	 * request that fails is removed from the cache so it can be retried.
	 *
	 * @param hashtag the hashtag, without the # sign
	 * @param maxId   if present, fetch the posts older than this id
	 * @param minId   if present, fetch the posts newer than this id
	 * @return the page of posts once it is available
	 * @author Tahereh Bijani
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
	 * Builds the cache key for one page of a hashtag. Hashtags are
	 * case-insensitive, so the key uses the lower-case form.
	 *
	 * @param hashtag     the hashtag, without the # sign
	 * @param olderThanId the older-than cursor, if any
	 * @param newerThanId the newer-than cursor, if any
	 * @return a key unique to this hashtag and page
	 * @author Tahereh Bijani
	 */
	private String cacheKey(String hashtag, Optional<String> olderThanId,
			Optional<String> newerThanId) {
		return hashtag.toLowerCase(Locale.ROOT) + "|max="
				+ olderThanId.orElse("") + "|min=" + newerThanId.orElse("");
	}

	
	/**
	 * Gets the newest posts of a hashtag directly from Mastodon, without the
	 * cache, so that new posts are always found. Used by the live updates of
	 * Delivery 2.
	 *
	 * @param hashtag     the hashtag, without the # sign
	 * @param newerThanId if present, only the posts newer than this id; empty
	 *                    for the latest posts
	 * @return the posts, once Mastodon has answered
	 * @author Tahereh Bijani
	 */
	public CompletionStage<List<Post>> fetchNewerPosts(String hashtag,
			Optional<String> newerThanId) {
		return mastodonClient
				.fetchPostsByHashtag(hashtag, Optional.empty(), newerThanId)
				.thenApply(PostPage::posts);
	}
}
