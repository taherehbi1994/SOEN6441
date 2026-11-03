package services;

import models.Account;
import models.Post;
import org.junit.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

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
 */
 
public class SearchServiceTest {

    
    private final MastodonClient mastodon = mock(MastodonClient.class);

    private final SearchService service = new SearchService(mastodon);

  
    private final List<Post> javaPosts = List.of(new Post("1",
            new Account("10", "alice", "alice@mastodon.social", "Alice", false, false),
            Instant.parse("2026-11-01T12:00:00Z"), "en", "I love Java",
            "https://mastodon.social/@alice/1", "public"));

    private List<Post> search(String hashtag) {
        return service.searchPosts(hashtag, Optional.empty()).toCompletableFuture().join();
    }

   
    @Test
    public void secondSearchComesFromCache() {
        when(mastodon.fetchPostsByHashtag("java", Optional.empty()))
                .thenReturn(CompletableFuture.completedFuture(javaPosts));

        assertEquals(javaPosts, search("java"));
        assertEquals(javaPosts, search("java"));

        verify(mastodon, times(1)).fetchPostsByHashtag("java", Optional.empty());
    }

   
    
    @Test
    public void failedSearchIsTriedAgain() {
        when(mastodon.fetchPostsByHashtag("java", Optional.empty()))
                .thenReturn(CompletableFuture.failedFuture(new MastodonApiException(503)))
                .thenReturn(CompletableFuture.completedFuture(javaPosts));

        assertThrows(CompletionException.class, () -> search("java"));
        assertEquals(javaPosts, search("java"));

        verify(mastodon, times(2)).fetchPostsByHashtag("java", Optional.empty());
    }

    @Test
    public void upperAndLowerCaseShareTheCache() {
        when(mastodon.fetchPostsByHashtag("Java", Optional.empty()))
                .thenReturn(CompletableFuture.completedFuture(javaPosts));

        assertEquals(javaPosts, search("Java"));
        assertEquals(javaPosts, search("java"));

        verify(mastodon, times(1)).fetchPostsByHashtag("Java", Optional.empty());
    }
}