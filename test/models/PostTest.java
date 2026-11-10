package models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.time.Instant;

import org.junit.Test;

import play.libs.Json;

/**
 * Unit tests for {@link Post}.
 * <p>
 * Equivalence classes: JSON with every field (HTML content), JSON with an
 * invalid date, and JSON with no fields.
 *
 * @author Amr Abdalla
 */
public class PostTest {

	/** A post as Mastodon returns it, with HTML in its content. */
	private static final String POST_JSON = "{" + "\"id\": \"1\","
			+ "\"created_at\": \"2026-11-01T12:00:00Z\","
			+ "\"language\": \"en\","
			+ "\"content\": \"<p>I love <b>Java</b></p>\","
			+ "\"url\": \"https://mastodon.social/@alice/1\","
			+ "\"visibility\": \"public\","
			+ "\"account\": {\"id\": \"10\", \"acct\": \"alice\"}" + "}";

	/**
	 * Every field is read, the date is parsed and the HTML is turned into plain
	 * text.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void fromJson_allFields_readsEveryField() {
		Post post = Post.fromJson(Json.parse(POST_JSON));

		assertEquals("1", post.id());
		assertEquals(Instant.parse("2026-11-01T12:00:00Z"), post.createdAt());
		assertEquals("en", post.language());
		assertEquals("I love Java", post.content());
		assertEquals("https://mastodon.social/@alice/1", post.url());
		assertEquals("public", post.visibility());
		assertEquals("10", post.author().id());
		assertEquals("alice", post.author().acct());
	}

	/**
	 * A date that cannot be parsed gives a null creation time instead of an
	 * error.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void fromJson_invalidDate_createdAtIsNull() {
		Post post = Post.fromJson(
				Json.parse("{\"id\": \"1\", \"created_at\": \"yesterday\"}"));

		assertEquals("1", post.id());
		assertNull(post.createdAt());
	}

	/**
	 * Missing fields fall back to empty strings, an empty author and no date.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void fromJson_noFields_usesDefaults() {
		Post post = Post.fromJson(Json.parse("{}"));

		assertEquals("", post.id());
		assertNull(post.createdAt());
		assertEquals("", post.language());
		assertEquals("", post.content());
		assertEquals("", post.url());
		assertEquals("", post.visibility());
		assertEquals("", post.author().id());
	}

	/**
	 * toString lists every field, one per line.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void toString_listsEveryField() {
		Account author = new Account("10", "alice", "alice", "Alice", false,
				false);
		Post post = new Post("1", author, Instant.parse("2026-11-01T12:00:00Z"),
				"en", "Hi", "https://mastodon.social/@alice/1", "public");

		assertEquals("Post {\n" + "id='1'\n"
				+ "author= Account {id='10', username='alice', acct='alice', displayName='Alice',"
				+ " locked=false, bot=false}\n"
				+ "created At= 2026-11-01T12:00:00Z\n" + "language= 'en'\n"
				+ "visibility= 'public'\n"
				+ "url= 'https://mastodon.social/@alice/1'\n"
				+ "content= 'Hi'\n" + "}\n", post.toString());
	}
}
