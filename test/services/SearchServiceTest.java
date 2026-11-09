package services;

import models.Account;
import models.Post;
import models.PostPage;
import org.junit.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for SearchService.
 *
 * @author Tahereh Bijani
 * @author Amr Abdalla
 */
public class SearchServiceTest {

    private final MastodonClient mastodon = mock(MastodonClient.class);

    private final SearchService service = new SearchService(mastodon);

    private final List<Post> javaPosts = List.of(new Post("1",
            new Account("10", "alice", "alice@mastodon.social", "Alice", false, false),
            Instant.parse("2026-11-01T12:00:00Z"), "en", "I love Java",
            "https://mastodon.social/@alice/1", "public"));

    private final PostPage javaPage = new PostPage(javaPosts, Optional.empty(), Optional.empty());

    /**
     * Searches the first page of a hashtag and returns its posts.
     *
     * @param hashtag the hashtag
     * @return the posts of the first page
     * @author Tahereh Bijani
     */
    private List<Post> search(String hashtag) {
        return service.searchPosts(hashtag, Optional.empty(), Optional.empty())
                .toCompletableFuture().join().posts();
    }

    /**
     * Tests that a second search of the same hashtag comes from the cache.
     *
     * @author Tahereh Bijani
     */
    @Test
    public void secondSearchComesFromCache() {
        when(mastodon.fetchPostsByHashtag("java", Optional.empty(), Optional.empty()))
                .thenReturn(CompletableFuture.completedFuture(javaPage));

        assertEquals(javaPosts, search("java"));
        assertEquals(javaPosts, search("java"));

        verify(mastodon, times(1)).fetchPostsByHashtag("java", Optional.empty(), Optional.empty());
    }

    /**
     * Tests that a failed search is not cached and is tried again.
     *
     * @author Tahereh Bijani
     */
    @Test
    public void failedSearchIsTriedAgain() {
        when(mastodon.fetchPostsByHashtag("java", Optional.empty(), Optional.empty()))
                .thenReturn(CompletableFuture.failedFuture(new MastodonApiException(503)))
                .thenReturn(CompletableFuture.completedFuture(javaPage));

        assertThrows(CompletionException.class, () -> search("java"));
        assertEquals(javaPosts, search("java"));

        verify(mastodon, times(2)).fetchPostsByHashtag("java", Optional.empty(), Optional.empty());
    }

    /**
     * Tests that upper and lower case hashtags share the same cache entry.
     *
     * @author Tahereh Bijani
     */
    @Test
    public void upperAndLowerCaseShareTheCache() {
        when(mastodon.fetchPostsByHashtag("Java", Optional.empty(), Optional.empty()))
                .thenReturn(CompletableFuture.completedFuture(javaPage));

        assertEquals(javaPosts, search("Java"));
        assertEquals(javaPosts, search("java"));

        verify(mastodon, times(1)).fetchPostsByHashtag("Java", Optional.empty(), Optional.empty());
    }

    /**
     * Creates a post with the given id by a fixed author.
     *
     * @param id the post id
     * @return the post
     * @author Amr Abdalla
     */
    private static Post post(String id) {
        return new Post(id, new Account("10", "alice", "alice", "Alice", false, false),
                Instant.parse("2026-11-01T12:00:00Z"), "en", "post " + id,
                "https://mastodon.social/@alice/" + id, "public");
    }

    /**
     * Stubs the first page of the java hashtag.
     *
     * @param page the page Mastodon should return
     * @author Amr Abdalla
     */
    private void firstPageIs(PostPage page) {
        when(mastodon.fetchPostsByHashtag("java", Optional.empty(), Optional.empty()))
                .thenReturn(CompletableFuture.completedFuture(page));
    }

    /**
     * An empty first page means the top of the timeline is reached, so the
     * newer cursor is removed.
     *
     * @author Amr Abdalla
     */
    @Test
    public void emptyFirstPageHasNoNewerCursor() {
        firstPageIs(new PostPage(List.of(), Optional.empty(), Optional.of("7")));

        PostPage page = service.searchPosts("java", Optional.empty(), Optional.empty())
                .toCompletableFuture().join();

        assertEquals(new PostPage(List.of(), Optional.empty(), Optional.empty()), page);
    }

    /**
     * An older page that does not contain the newest post keeps its newer
     * cursor, so a "Previous" link is still offered.
     *
     * @author Amr Abdalla
     */
    @Test
    public void olderPageKeepsNewerCursor() {
        firstPageIs(new PostPage(List.of(post("3"), post("2")), Optional.of("2"), Optional.of("3")));
        PostPage older = new PostPage(List.of(post("1")), Optional.of("1"), Optional.of("1"));
        when(mastodon.fetchPostsByHashtag("java", Optional.of("2"), Optional.empty()))
                .thenReturn(CompletableFuture.completedFuture(older));

        PostPage page = service.searchPosts("java", Optional.of("2"), Optional.empty())
                .toCompletableFuture().join();

        assertEquals(older, page);
    }

    /**
     * A newer page that contains the newest post of the first page loses its
     * newer cursor, so no "Previous" link is offered past the top.
     *
     * @author Amr Abdalla
     */
    @Test
    public void newerPageReachingTopHasNoNewerCursor() {
        firstPageIs(new PostPage(List.of(post("3"), post("2")), Optional.of("2"), Optional.of("3")));
        List<Post> newest = List.of(post("3"), post("2"));
        when(mastodon.fetchPostsByHashtag("java", Optional.empty(), Optional.of("1")))
                .thenReturn(CompletableFuture.completedFuture(
                        new PostPage(newest, Optional.of("2"), Optional.of("3"))));

        PostPage page = service.searchPosts("java", Optional.empty(), Optional.of("1"))
                .toCompletableFuture().join();

        assertEquals(new PostPage(newest, Optional.of("2"), Optional.empty()), page);
    }

    /**
     * A post on an already loaded page is found without calling Mastodon
     * again.
     *
     * @author Amr Abdalla
     */
    @Test
    public void findPostOnCachedPageDoesNotFetchAgain() {
        firstPageIs(new PostPage(List.of(post("3"), post("2")), Optional.of("2"), Optional.of("3")));
        when(mastodon.fetchPostsByHashtag("java", Optional.of("2"), Optional.empty()))
                .thenReturn(CompletableFuture.completedFuture(
                        new PostPage(List.of(post("1")), Optional.empty(), Optional.of("1"))));
        service.searchPosts("java", Optional.of("2"), Optional.empty()).toCompletableFuture().join();

        Optional<Post> found = service.findPost("java", "1").toCompletableFuture().join();

        assertEquals(Optional.of("1"), found.map(Post::getId));
        verify(mastodon, times(1)).fetchPostsByHashtag("java", Optional.empty(), Optional.empty());
        verify(mastodon, times(1)).fetchPostsByHashtag("java", Optional.of("2"), Optional.empty());
    }

    /**
     * A post of a hashtag that was never searched is looked up on its first
     * page.
     *
     * @author Amr Abdalla
     */
    @Test
    public void findPostWithEmptyCacheFetchesFirstPage() {
        firstPageIs(javaPage);

        Optional<Post> found = service.findPost("java", "1").toCompletableFuture().join();

        assertEquals(Optional.of("1"), found.map(Post::getId));
        verify(mastodon, times(1)).fetchPostsByHashtag("java", Optional.empty(), Optional.empty());
    }

    /**
     * An id that is on no page gives an empty result, using the cached first
     * page instead of a new request.
     *
     * @author Amr Abdalla
     */
    @Test
    public void findPostUnknownIdReturnsEmpty() {
        firstPageIs(javaPage);
        search("java");

        Optional<Post> found = service.findPost("java", "999").toCompletableFuture().join();

        assertEquals(Optional.empty(), found);
        verify(mastodon, times(1)).fetchPostsByHashtag("java", Optional.empty(), Optional.empty());
    }

    /**
     * Pages of another hashtag are never searched, even one whose name starts
     * with the requested hashtag ("javascript" for "java").
     *
     * @author Amr Abdalla
     */
    @Test
    public void findPostIgnoresOtherHashtags() {
        when(mastodon.fetchPostsByHashtag("javascript", Optional.empty(), Optional.empty()))
                .thenReturn(CompletableFuture.completedFuture(javaPage));
        firstPageIs(new PostPage(List.of(), Optional.empty(), Optional.empty()));
        search("javascript");

        Optional<Post> found = service.findPost("java", "1").toCompletableFuture().join();

        assertEquals(Optional.empty(), found);
    }

    /**
     * Pages that are still loading, or that failed but are still in the
     * cache, are skipped instead of being waited for or read.
     * <p>
     * A failed page is normally removed from the cache as soon as it fails;
     * a mocked stage that never runs that removal keeps it there, to cover the
     * moment between the failure and its removal.
     *
     * @author Amr Abdalla
     */
    @Test
    @SuppressWarnings("unchecked")
    public void findPostSkipsLoadingAndFailedPages() {
        firstPageIs(javaPage);
        when(mastodon.fetchPostsByHashtag("java", Optional.of("5"), Optional.empty()))
                .thenReturn(new CompletableFuture<>());
        CompletionStage<PostPage> failedNotRemoved = mock(CompletionStage.class);
        when(failedNotRemoved.toCompletableFuture())
                .thenReturn(CompletableFuture.failedFuture(new MastodonApiException(503)));
        when(mastodon.fetchPostsByHashtag("java", Optional.of("6"), Optional.empty()))
                .thenReturn(failedNotRemoved);
        service.searchPosts("java", Optional.of("5"), Optional.empty());
        service.searchPosts("java", Optional.of("6"), Optional.empty());

        Optional<Post> found = service.findPost("java", "999").toCompletableFuture().join();

        assertEquals(Optional.empty(), found);
        verify(mastodon, times(1)).fetchPostsByHashtag("java", Optional.empty(), Optional.empty());
    }
}
