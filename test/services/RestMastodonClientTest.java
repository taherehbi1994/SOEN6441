package services;

import com.fasterxml.jackson.databind.JsonNode;
import com.typesafe.config.Config;
import models.PostPage;
import org.junit.Before;
import org.junit.Test;
import play.libs.Json;
import play.libs.ws.WSClient;
import play.libs.ws.WSRequest;
import play.libs.ws.WSResponse;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for the request and response handling of {@link RestMastodonClient}.
 * Mastodon is never called:
 *  the HTTP client, the request and the response are mocks.
 *
 * @author Tahereh Bijani
 * @author Amr Abdalla
 */
public class RestMastodonClientTest {

    /** One Mastodon post, as returned by the API. */
    private static final String ONE_POST = "[{"
            + "\"id\": \"1\","
            + "\"created_at\": \"2026-11-01T12:00:00Z\","
            + "\"language\": \"en\","
            + "\"content\": \"<p>I love Java</p>\","
            + "\"url\": \"https://mastodon.social/@alice/1\","
            + "\"visibility\": \"public\","
            + "\"account\": {\"id\": \"10\", \"username\": \"alice\", \"acct\": \"alice\","
            + " \"display_name\": \"Alice\", \"bot\": false, \"locked\": false}"
            + "}]";

    private final WSClient ws = mock(WSClient.class);
    private final WSRequest request = mock(WSRequest.class);
    private final WSResponse response = mock(WSResponse.class);
    private final Config config = mock(Config.class);

    /**
     * Makes the mocked request return itself for every builder call, and the
     * mocked response when it is sent.
     *
     * @author Tahereh Bijani
     */
    @Before
    public void setUp() {
         when(config.getString("mastodon.instance")).thenReturn("https://mastodon.social");
         when(config.hasPath("mastodon.token")).thenReturn(true);
         when(config.getString("mastodon.token")).thenReturn("secret");

        when(ws.url(anyString())).thenReturn(request);
        when(request.addHeader(anyString(), anyString())).thenReturn(request);
        when(request.addQueryParameter(anyString(), anyString())).thenReturn(request);
         doReturn(CompletableFuture.completedFuture(response)).when(request).get();

        when(response.getStatus()).thenReturn(200);
         when(response.getSingleHeader("Link")).thenReturn(Optional.empty());
    }

    /**
     * Fetches the first page of a  hashtag and waits for the result.
     *
     * @param client the client to use
     * @param olderThanId the max_id to send ,  if any
     * @return the page returned by the client
     * @author Tahereh Bijani
     */
    private PostPage fetch(RestMastodonClient client, Optional<String> olderThanId) {
        return client.fetchPostsByHashtag("java", olderThanId, Optional.empty())
                .toCompletableFuture().join();
    }

    /**
     * Tests that the request goes to the hashtag timeline with the token 
     *  and
     * the limit,  
     * and that the JSON posts are turned into Post objects
     *
     * @author Tahereh Bijani
     */
    @Test
    public void fetchReturnsPostsFromJson() {
        JsonNode json = Json.parse(ONE_POST);
        when(response.asJson()).thenReturn(json);

        PostPage page = fetch(new RestMastodonClient(ws, config), Optional.empty());

        verify(ws).url("https://mastodon.social/api/v1/timelines/tag/java");
        verify(request).addHeader("Authorization", "Bearer secret");
        verify(request).addQueryParameter("limit", "40");
        verify(request, never()).addQueryParameter(eq("max_id"), anyString());

        assertEquals(1, page.posts().size());
        assertEquals("1", page.posts().get(0).getId());
        assertEquals("I love Java", page.posts().get(0).getContent());
    }

    /**
     * Tests that  max_id is sent when older posts are requested
     *
     * @author Tahereh Bijani
     */
    @Test
    public void fetchSendsMaxIdForOlderPosts() {
        when(response.asJson()).thenReturn(Json.parse("[]"));

        PostPage page = fetch(new RestMastodonClient(ws, config), Optional.of("99"));

        verify(request).addQueryParameter("max_id", "99");
        assertTrue(page.posts().isEmpty());
    }

    /**
     * Tests that  an error status from Mastodon becomes a MastodonApiException
     * with the same  status
     *
     * @author  Tahereh Bijani
     */
    @Test
    public void errorStatusThrowsMastodonApiException() {
        when(response.getStatus()).thenReturn(401);
         RestMastodonClient client = new RestMastodonClient(ws, config);

        CompletionException error = assertThrows(CompletionException.class,
                  () -> fetch(client, Optional.empty()));

        assertTrue(error.getCause() instanceof MastodonApiException);
        assertEquals(401, ((MastodonApiException) error.getCause()).getStatus());
    }

    /**
     * Tests that an empty token is used when none is configured.
     *
     * @author  Tahereh Bijani
     */
    @Test
    public void missingTokenSendsEmptyBearer() {
        when(config.hasPath("mastodon.token")).thenReturn(false);
        when(response.asJson()).thenReturn(Json.parse("[]"));

        fetch(new RestMastodonClient(ws, config), Optional.empty());

        verify(request).addHeader("Authorization", "Bearer ");
    }

    /**
     * Tests that min_id is sent, and max_id is not, when newer posts are
     * requested.
     *
     * @author Amr Abdalla
     */
    @Test
    public void fetchSendsMinIdForNewerPosts() {
        when(response.asJson()).thenReturn(Json.parse("[]"));

        new RestMastodonClient(ws, config)
                .fetchPostsByHashtag("java", Optional.empty(), Optional.of("77"))
                .toCompletableFuture().join();

        verify(request).addQueryParameter("min_id", "77");
        verify(request, never()).addQueryParameter(eq("max_id"), anyString());
    }

    /**
     * Tests that the older and newer cursors are read from the Link header.
     *
     * @author Amr Abdalla
     */
    @Test
    public void linkHeaderGivesBothCursors() {
        when(response.asJson()).thenReturn(Json.parse("[]"));
        when(response.getSingleHeader("Link")).thenReturn(Optional.of(
                "<https://mastodon.social/api/v1/timelines/tag/java?max_id=111>; rel=\"next\", "
                + "<https://mastodon.social/api/v1/timelines/tag/java?min_id=222>; rel=\"prev\""));

        PostPage page = fetch(new RestMastodonClient(ws, config), Optional.empty());

        assertEquals(Optional.of("111"), page.olderCursor());
        assertEquals(Optional.of("222"), page.newerCursor());
    }

    /**
     * Tests that a missing Link header gives no cursors.
     *
     * @author Amr Abdalla
     */
    @Test
    public void missingLinkHeaderGivesNoCursors() {
        when(response.asJson()).thenReturn(Json.parse("[]"));

        PostPage page = fetch(new RestMastodonClient(ws, config), Optional.empty());

        assertEquals(Optional.empty(), page.olderCursor());
        assertEquals(Optional.empty(), page.newerCursor());
    }
}
