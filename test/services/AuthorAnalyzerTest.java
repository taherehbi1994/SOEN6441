package services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;

import models.Account;
import models.Post;

/**
 * Unit tests for {@link AuthorAnalyzer}.
 * <p>
 * Equivalence classes: null input, empty input, input with only unusable
 * posts, a single post, one author with many posts, all authors tied, a
 * clear winner with ties below, a tie at the top, case in the acct
 * tie-break, and authors sharing a display name or changing it.
 *
 * @author Amr Abdalla
 */
public class AuthorAnalyzerTest {

    /** The analyzer under test. */
    private AuthorAnalyzer analyzer;

    /** Counter used to give every test post a unique id. */
    private int nextPostId;

    /**
     * Creates a fresh analyzer before each test.
     *
     * @author Amr Abdalla
     */
    @Before
    public void setUp() {
        analyzer = new AuthorAnalyzer();
        nextPostId = 0;
    }

    /**
     * Creates an account whose display name is its acct.
     *
     * @param id   the account id
     * @param acct the account handle
     * @return the account
     * @author Amr Abdalla
     */
    private static Account account(String id, String acct) {
        return account(id, acct, acct);
    }

    /**
     * Creates an account.
     *
     * @param id          the account id
     * @param acct        the account handle
     * @param displayName the display name
     * @return the account
     * @author Amr Abdalla
     */
    private static Account account(String id, String acct, String displayName) {
        return new Account(id, acct, acct, displayName, false, false);
    }

    /**
     * Creates a post written by the given author.
     *
     * @param author the author of the post
     * @return a post with a unique id
     * @author Amr Abdalla
     */
    private Post post(Account author) {
        nextPostId++;
        return new Post(String.valueOf(nextPostId), author, null, "en", "text", "url", "public");
    }

    /**
     * Turns a ranking into "acct=count" strings so whole rankings can be
     * compared, including their iteration order.
     *
     * @param ranking the ranking to describe
     * @return one "acct=count" string per entry, in order
     * @author Amr Abdalla
     */
    private static List<String> describe(Map<Account, Long> ranking) {
        return ranking.entrySet().stream()
                .map(entry -> entry.getKey().getAcct() + "=" + entry.getValue())
                .toList();
    }

    /**
     * A null list of posts gives an empty ranking.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_nullPosts_returnsEmpty() {
        assertEquals(Map.of(), analyzer.rankAuthors(null));
    }

    /**
     * An empty list of posts gives an empty ranking.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_emptyPosts_returnsEmpty() {
        assertEquals(Map.of(), analyzer.rankAuthors(List.of()));
    }

    /**
     * Null posts and posts without an author are ignored; if nothing else is
     * left, the ranking is empty.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_onlyUnusablePosts_returnsEmpty() {
        List<Post> posts = new ArrayList<>();
        posts.add(null);
        posts.add(post(null));
        assertEquals(Map.of(), analyzer.rankAuthors(posts));
    }

    /**
     * Unusable posts are skipped but the other posts are still counted.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_mixedWithUnusablePosts_countsOnlyUsable() {
        Account alice = account("1", "alice");
        List<Post> posts = new ArrayList<>();
        posts.add(post(alice));
        posts.add(null);
        posts.add(post(null));
        posts.add(post(alice));
        assertEquals(List.of("alice=2"), describe(analyzer.rankAuthors(posts)));
    }

    /**
     * A single post gives a single author with one post, and the entry keeps
     * that author's account.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_singlePost_returnsThatAuthorWithOne() {
        Account alice = account("1", "alice");
        Map<Account, Long> ranking = analyzer.rankAuthors(List.of(post(alice)));
        assertEquals(1, ranking.size());
        assertSame(alice, ranking.keySet().iterator().next());
        assertEquals(Long.valueOf(1L), ranking.get(alice));
    }

    /**
     * Several posts by one author are counted together.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_oneAuthorManyPosts_countsAll() {
        Account alice = account("1", "alice");
        List<Post> posts = List.of(post(alice), post(alice), post(alice));
        assertEquals(List.of("alice=3"), describe(analyzer.rankAuthors(posts)));
    }

    /**
     * When every author has one post, all are kept and sorted by acct.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_allTiedAtOne_sortedByAcct() {
        List<Post> posts = List.of(
                post(account("3", "carol")),
                post(account("1", "alice")),
                post(account("2", "bob")));
        assertEquals(List.of("alice=1", "bob=1", "carol=1"),
                describe(analyzer.rankAuthors(posts)));
    }

    /**
     * A clear winner comes first, followed by the tied authors in acct order.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_clearWinnerWithTiesBelow_winnerFirst() {
        Account alice = account("1", "alice");
        Account bob = account("2", "bob");
        Account zoe = account("3", "zoe");
        List<Post> posts = List.of(post(bob), post(zoe), post(zoe), post(alice), post(zoe));
        assertEquals(List.of("zoe=3", "alice=1", "bob=1"),
                describe(analyzer.rankAuthors(posts)));
    }

    /**
     * Authors tied for the most posts are ordered by acct, whatever order
     * their posts arrived in, and stay ahead of authors with fewer posts.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_tieAtTop_brokenByAcct() {
        Account alice = account("1", "alice");
        Account bob = account("2", "bob");
        Account carol = account("3", "carol");
        List<Post> posts = List.of(post(bob), post(carol), post(bob), post(alice), post(alice));
        assertEquals(List.of("alice=2", "bob=2", "carol=1"),
                describe(analyzer.rankAuthors(posts)));
    }

    /**
     * The acct tie-break ignores case.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_tieBreakIgnoresCase() {
        List<Post> posts = List.of(
                post(account("1", "Bob")),
                post(account("2", "alice")));
        assertEquals(List.of("alice=1", "Bob=1"), describe(analyzer.rankAuthors(posts)));
    }

    /**
     * Authors with the same display name but different accounts are counted
     * separately, because grouping is by account id.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_sameDisplayNameDifferentIds_countedSeparately() {
        Account first = account("1", "sam@a.social", "Sam");
        Account second = account("2", "sam@b.social", "Sam");
        List<Post> posts = List.of(post(first), post(second), post(second));
        assertEquals(List.of("sam@b.social=2", "sam@a.social=1"),
                describe(analyzer.rankAuthors(posts)));
    }

    /**
     * Posts from the same account id are counted together even if the display
     * name changed between them; the entry keeps the first account seen.
     *
     * @author Amr Abdalla
     */
    @Test
    public void rankAuthors_sameIdDifferentDisplayName_countedTogether() {
        Account before = account("1", "alice", "Alice");
        Account after = account("1", "alice", "Alice (on holiday)");
        Map<Account, Long> ranking = analyzer.rankAuthors(Arrays.asList(post(before), post(after)));
        assertEquals(1, ranking.size());
        assertSame(before, ranking.keySet().iterator().next());
        assertEquals(Long.valueOf(2L), ranking.get(before));
    }

    /**
     * The returned ranking cannot be modified by callers.
     *
     * @author Amr Abdalla
     */
    @Test(expected = UnsupportedOperationException.class)
    public void rankAuthors_resultIsUnmodifiable() {
        analyzer.rankAuthors(List.of(post(account("1", "alice")))).clear();
    }
}
