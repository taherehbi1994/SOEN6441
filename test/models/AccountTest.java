package models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import play.libs.Json;

/**
 * Unit tests for {@link Account}.
 * <p>
 * Equivalence classes: JSON with every field, JSON with no fields; equality
 * with the same id, a different id, null and another type.
 *
 * @author Amr Abdalla
 */
public class AccountTest {

    /** An account as Mastodon returns it inside a post. */
    private static final String ALICE_JSON = "{\"id\": \"10\", \"username\": \"alice\","
            + " \"acct\": \"alice@mastodon.social\", \"display_name\": \"Alice\","
            + " \"locked\": true, \"bot\": true}";

    /**
     * Every field of the JSON account is read into the matching getter.
     *
     * @author Amr Abdalla
     */
    @Test
    public void fromJson_allFields_readsEveryField() {
        Account account = Account.fromJson(Json.parse(ALICE_JSON));

        assertEquals("10", account.getId());
        assertEquals("alice", account.getUsername());
        assertEquals("alice@mastodon.social", account.getAcct());
        assertEquals("Alice", account.getDisplayName());
        assertTrue(account.isLocked());
        assertTrue(account.isBot());
    }

    /**
     * Missing fields fall back to empty strings and false.
     *
     * @author Amr Abdalla
     */
    @Test
    public void fromJson_noFields_usesDefaults() {
        Account account = Account.fromJson(Json.parse("{}"));

        assertEquals("", account.getId());
        assertEquals("", account.getUsername());
        assertEquals("", account.getAcct());
        assertEquals("", account.getDisplayName());
        assertFalse(account.isLocked());
        assertFalse(account.isBot());
    }

    /**
     * Two accounts with the same id are equal and have the same hash code,
     * even if their other details differ.
     *
     * @author Amr Abdalla
     */
    @Test
    public void equals_sameId_equalWithSameHashCode() {
        Account before = new Account("10", "alice", "alice", "Alice", false, false);
        Account after = new Account("10", "alice", "alice", "Alice (on holiday)", true, false);

        assertEquals(before, after);
        assertEquals(before.hashCode(), after.hashCode());
    }

    /**
     * Accounts with different ids are not equal, even with the same names.
     *
     * @author Amr Abdalla
     */
    @Test
    public void equals_differentId_notEqual() {
        Account first = new Account("10", "sam", "sam", "Sam", false, false);
        Account second = new Account("11", "sam", "sam", "Sam", false, false);

        assertNotEquals(first, second);
    }

    /**
     * An account is never equal to null or to an object of another type.
     *
     * @author Amr Abdalla
     */
    @Test
    public void equals_nullOrOtherType_notEqual() {
        Account account = new Account("10", "alice", "alice", "Alice", false, false);

        assertFalse(account.equals(null));
        assertFalse(account.equals("10"));
    }

    /**
     * toString lists every field.
     *
     * @author Amr Abdalla
     */
    @Test
    public void toString_listsEveryField() {
        Account account = new Account("10", "alice", "alice@mastodon.social", "Alice", true, false);

        assertEquals("Account {id='10', username='alice', acct='alice@mastodon.social',"
                + " displayName='Alice', locked=true, bot=false}", account.toString());
    }
}
