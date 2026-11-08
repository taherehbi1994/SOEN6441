package models;

import org.junit.Test;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * Unit tests for Readability.
 *
 * @author Tahereh Bijani
 */
public class ReadabilityTest {

    /** Sentence: 6 words, 1 sentence, 6 syllables. */
    private static final String SIMPLE = "The cat sat on the mat.";

    /**
     * Tests the reading ease of a simple sentence.
     *
     * @author Tahereh Bijani
     */
    @Test
    public void readingEaseOfSimpleText() {
        assertEquals(116.145, Readability.readingEase(SIMPLE), 0.001);
    }

    /**
     * Tests the grade level of a simple sentence.
     *
     * @author Tahereh Bijani
     */
    @Test
    public void gradeLevelOfSimpleText() {
        assertEquals(-1.45, Readability.gradeLevel(SIMPLE), 0.001);
    }

    /**
     * Tests that a text with only a link gives 0 for both scores.
     *
     * @author Tahereh Bijani
     */
    @Test
    public void textWithoutWordsGivesZero() {
        String onlyLink = "https://mastodon.social";
        assertEquals(0, Readability.readingEase(onlyLink), 0.001);
        assertEquals(0, Readability.gradeLevel(onlyLink), 0.001);
    }

    /**
     * Tests the syllable count of a few words, including silent "e" and "le".
     *
     * @author Tahereh Bijani
     */
    @Test
    public void countsSyllables() {
        assertEquals(1, Readability.syllables("make"));
        assertEquals(2, Readability.syllables("table"));
        assertEquals(1, Readability.syllables("be"));
        assertEquals(1, Readability.syllables("cat"));
    }

    /**
     * Tests the average scores of a list of posts.
     *
     * @author Tahereh Bijani
     */
    @Test
    public void averageOfPosts() {
        Account author = new Account("1", "u", "u", "User", false, false);
        Post simple = new Post("1", author, Instant.now(), "en", SIMPLE, "https://x", "public");
        Post noWords = new Post("2", author, Instant.now(), "en", "https://mastodon.social", "https://x", "public");
        List<Post> posts = List.of(simple, noWords);

        assertEquals(58.0725, Readability.averageReadingEase(posts), 0.001);
        assertEquals(-0.725, Readability.averageGradeLevel(posts), 0.001);
    }

    /**
     * Tests that the average of an empty list is 0.
     *
     * @author Tahereh Bijani
     */
    @Test
    public void averageOfNoPostsIsZero() {
        assertEquals(0, Readability.averageReadingEase(Collections.emptyList()), 0.001);
        assertEquals(0, Readability.averageGradeLevel(Collections.emptyList()), 0.001);
    }
    /**
     * Tests that hashtags and mentions are ignored.
     *
     */
    @Test
    public void ignoresHashtagsAndMentions() {
        assertEquals(Readability.readingEase("I like this spot"),
                Readability.readingEase("I like this spot @florn #Zelda #OcarinaOfTime"), 0.001);
    }
}