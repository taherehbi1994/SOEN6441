package models;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/*
 *  @author Tahereh Bijani
 */
public class ReadabilityTest {

    /** Simple sentence used in the tests: 6 words, 1 sentence, 6 syllables. */
    private static final String SIMPLE = "The cat sat on the mat.";
    @Test
    public void readingEaseOfSimpleText() {
        assertEquals(116.145, Readability.readingEase(SIMPLE), 0.001);
    }

    @Test
    public void gradeLevelOfSimpleText() {
        assertEquals(-1.45, Readability.gradeLevel(SIMPLE), 0.001);
    }

    @Test
    public void textWithoutWordsGivesZero() {
         String onlyLink = "https://mastodon.social";
         assertEquals(0, Readability.readingEase(onlyLink), 0.001);
         assertEquals(0, Readability.gradeLevel(onlyLink), 0.001);
    }

    @Test
    public void countsSyllables() {
        assertEquals(1, Readability.syllables("make"));
        assertEquals(2, Readability.syllables("table"));
        assertEquals(1, Readability.syllables("be"));
        assertEquals(1, Readability.syllables("cat"));
    }
}