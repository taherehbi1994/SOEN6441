package services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

import org.junit.Before;
import org.junit.Test;

import models.Account;
import models.Post;
import models.Sentiment;

/**
 * SentimentAnalyzerTest
 *
 * @author Maliheh Sharafi
 * @author Amr Abdalla
 */
public class SentimentAnalyzerTest {

	private SentimentAnalyzer analyzer;

	/**
	 * Initializes the SentimentAnalyzer instance before each test.
	 *
	 * @author Maliheh Sharafi
	 */
	@Before
	public void setUp() {
		analyzer = new SentimentAnalyzer();
	}

	/**
	 * Tests HTML stripping on null, empty, whitespace-only, and tagged strings.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testStripHtml() {
		assertEquals("", analyzer.stripHtml(null));
		assertEquals("", analyzer.stripHtml(""));
		assertEquals("", analyzer.stripHtml("   "));
		assertEquals("Hello world",
				analyzer.stripHtml("<p>Hello <b>world</b></p>"));
		assertEquals("Sample text", analyzer.stripHtml(
				"<div class=\"content\"><span>Sample text</span></div>"));
	}

	/**
	 * Tests that analyzePost returns NEUTRAL when provided with null, empty, or
	 * whitespace-only inputs.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzePost_NullOrEmptyContent_ReturnsNeutral() {
		assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost(null));
		assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost(""));
		assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost("   "));
		assertEquals(Sentiment.NEUTRAL,
				analyzer.analyzeSinglePost("<p>   </p>"));
	}

	/**
	 * Tests that analyzePost returns NEUTRAL when content contains words but
	 * none match sentiment lexicons.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzePost_NoSentimentTokens_ReturnsNeutral() {
		String post = "<p>The package was delivered this morning at ten o'clock.</p>";
		assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost(post));
	}

	/**
	 * Tests that analyzePost detects happy words, emojis, and emoticons over
	 * the 70% threshold.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzePost_HappyTokensAboveThreshold_ReturnsHappy() {
		String post = "<p>This is a <b>great</b>, awesome, and wonderful joy! Only a tiny bit bad.</p>";
		assertEquals(Sentiment.HAPPY, analyzer.analyzeSinglePost(post));

		String emojiPost = "<p>Loving this update :-) ❤️ 👍</p>";
		assertEquals(Sentiment.HAPPY, analyzer.analyzeSinglePost(emojiPost));
	}

	/**
	 * Tests that analyzePost detects sad words, emojis, and emoticons over the
	 * 70% threshold.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzePost_SadTokensAboveThreshold_ReturnsSad() {
		// Tokens: terrible, awful, worst, broken, good => 4 sad / 5 decisive =
		// 80% > 70%
		String post = "<p>Terrible, awful, worst breakdown! Everything is broken. Good coffee though.</p>";
		assertEquals(Sentiment.SAD, analyzer.analyzeSinglePost(post));

		// Testing sad emoticons: :-( and 😭
		String emojiPost = "<p>Project crashed :-( 😭 💔</p>";
		assertEquals(Sentiment.SAD, analyzer.analyzeSinglePost(emojiPost));
	}

	/**
	 * Tests that analyzePost returns NEUTRAL when neither happy nor sad reaches
	 * > 70%.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzePost_TiedOrUnderThreshold_ReturnsNeutral() {
		String post = "<p>Good and nice features, but bad documentation.</p>";
		assertEquals(Sentiment.NEUTRAL, analyzer.analyzeSinglePost(post));
	}

	/**
	 * Tests that analyzeTimeline returns NEUTRAL when the posts collection is
	 * null or empty.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzeTimeline_NullOrEmptyList_ReturnsNeutral() {
		assertEquals(Sentiment.NEUTRAL, analyzer.analyzeTimeline(null));
		assertEquals(Sentiment.NEUTRAL,
				analyzer.analyzeTimeline(Collections.emptyList()));
	}

	/**
	 * Tests that analyzeTimeline returns NEUTRAL when all posts are evaluated
	 * as NEUTRAL.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzeTimeline_AllNeutralPosts_ReturnsNeutral() {
		List<String> posts = List.of(
				"Plain announcement text with no sentiment",
				"Regular update about server maintenance");
		assertEquals(Sentiment.NEUTRAL, analyzer.analyzeTimeline(posts));
	}

	/**
	 * Tests that analyzeTimeline aggregates posts and returns HAPPY when happy
	 * posts exceed 70%.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzeTimeline_HappyPostsDominant_ReturnsHappy() {
		List<String> posts = List.of("great awesome wonderful happy", // HAPPY
				"nice good best joy", // HAPPY
				"wonderful love glad", // HAPPY
				"terrible awful bad" // SAD
		);
		assertEquals(Sentiment.HAPPY, analyzer.analyzeTimeline(posts));
	}

	/**
	 * Tests that analyzeTimeline aggregates posts and returns SAD when sad
	 * posts exceed 70%.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzeTimeline_SadPostsDominant_ReturnsSad() {
		List<String> posts = List.of("terrible awful bad", // SAD
				"hate worst broken", // SAD
				"sad awful terrible", // SAD
				"great awesome happy" // HAPPY
		);
		assertEquals(Sentiment.SAD, analyzer.analyzeTimeline(posts));
	}

	/**
	 * Tests that analyzeTimeline returns NEUTRAL when decisive posts do not
	 * exceed the 70% threshold.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzeTimeline_TiedPosts_ReturnsNeutral() {
		List<String> posts = List.of("great awesome happy",
				"terrible awful bad");
		assertEquals(Sentiment.NEUTRAL, analyzer.analyzeTimeline(posts));
	}

	/**
	 * Tests that analyzePosts returns NEUTRAL when post list is null or empty
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzePost_EmptyOrNullPostList_ReturnsNeutral() {
		assertEquals(Sentiment.NEUTRAL, analyzer.analyzePosts(null));
		assertEquals(Sentiment.NEUTRAL,
				analyzer.analyzePosts(Collections.emptyList()));
	}

	/**
	 * Tests that a missing word list gives no words.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void testReadWords_MissingFile_ReturnsEmpty() {
		assertEquals(Set.of(), analyzer.readWords(null, "missing.txt"));
	}

	/**
	 * Tests that words are trimmed and lowercased, and blank lines skipped.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void testReadWords_BlankLinesAndCase_TrimsLowercasesAndSkipsBlanks() {
		InputStream words = new ByteArrayInputStream(
				"Good\r\n\n   \n  HAPPY  \n".getBytes(StandardCharsets.UTF_8));

		assertEquals(Set.of("good", "happy"),
				analyzer.readWords(words, "words.txt"));
	}

	/**
	 * Tests that a word list that fails while being read gives no words instead
	 * of an error.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void testReadWords_UnreadableFile_ReturnsEmpty() {
		InputStream broken = new InputStream() {
			@Override
			public int read() throws IOException {
				throw new IOException("disk error");
			}
		};

		assertEquals(Set.of(), analyzer.readWords(broken, "broken.txt"));
	}

	/**
	 * Tests that punctuation at the start of a post does not count as a token.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void testAnalyzePost_LeadingPunctuation_IgnoresEmptyToken() {
		assertEquals(Sentiment.HAPPY,
				analyzer.analyzeSinglePost("<p>(great)</p>"));
	}

	/**
	 * Tests that analyzePosts skips null posts and evaluates the content of the
	 * others.
	 *
	 * @author Amr Abdalla
	 */
	@Test
	public void testAnalyzePosts_HappyPostsWithNull_ReturnsHappy() {
		Account author = new Account("1", "alice", "alice", "Alice", false,
				false);
		Post happy = new Post("1", author,
				Instant.parse("2026-11-01T12:00:00Z"), "en",
				"great awesome wonderful", "https://mastodon.social/@alice/1",
				"public");

		assertEquals(Sentiment.HAPPY,
				analyzer.analyzePosts(Arrays.asList(happy, null, happy)));
	}

	/**
	 * Tests individual post sentiment mapping by post ID, including null/empty
	 * inputs and duplicate IDs.
	 *
	 * @author Maliheh Sharafi
	 */
	@Test
	public void testAnalyzePostsById() {
		assertTrue(analyzer.analyzePostsById(null).isEmpty());
		assertTrue(analyzer.analyzePostsById(Collections.emptyList()).isEmpty());

		Account author = new Account("1", "user", "user", "User", false, false);
		Post happy = new Post("101", author, Instant.now(), "en",
				"Great awesome day!", "https://mastodon.social/@user/101",
				"public");
		Post sad = new Post("102", author, Instant.now(), "en",
				"Terrible awful bug", "https://mastodon.social/@user/102",
				"public");
		Post neutral = new Post("103", author, Instant.now(), "en",
				"Deploying Java service", "https://mastodon.social/@user/103",
				"public");
		Post duplicateId = new Post("101", author, Instant.now(), "en",
				"Terrible bug", "https://mastodon.social/@user/101",
				"public");

		java.util.Map<String, Sentiment> result = analyzer.analyzePostsById(
				java.util.Arrays.asList(happy, sad, neutral, duplicateId, null));

		assertEquals(3, result.size());
		assertEquals(Sentiment.HAPPY, result.get("101"));
		assertEquals(Sentiment.SAD, result.get("102"));
		assertEquals(Sentiment.NEUTRAL, result.get("103"));
	}
}
