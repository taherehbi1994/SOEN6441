package services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Tests for {@link HashtagValidator}.
 *
 * @author Amr Abdalla
 */
public class HashtagValidatorTest {

	/**
	 * Tests that sanitize trims whitespace and removes a leading '#'.
	 */
	@Test
	public void sanitizeTrimsAndRemovesHash() {
		assertEquals("java", HashtagValidator.sanitize("  #java  "));
		assertEquals("java", HashtagValidator.sanitize("java"));
	}

	/**
	 * Tests that only the first '#' is removed.
	 */
	@Test
	public void sanitizeRemovesOnlyLeadingHash() {
		assertEquals("#java", HashtagValidator.sanitize("##java"));
	}

	/**
	 * Tests that sanitize turns null and blank input into an empty string.
	 */
	@Test
	public void sanitizeHandlesNullAndBlank() {
		assertEquals("", HashtagValidator.sanitize(null));
		assertEquals("", HashtagValidator.sanitize("   "));
		assertEquals("", HashtagValidator.sanitize("#"));
	}

	/**
	 * Tests that letters, digits and underscores are accepted.
	 */
	@Test
	public void isValidAcceptsLettersDigitsUnderscores() {
		assertTrue(HashtagValidator.isValid("java"));
		assertTrue(HashtagValidator.isValid("Java_17"));
	}

	/**
	 * Tests that null, empty and badly formatted hashtags are rejected.
	 */
	@Test
	public void isValidRejectsInvalidInput() {
		assertFalse(HashtagValidator.isValid(null));
		assertFalse(HashtagValidator.isValid(""));
		assertFalse(HashtagValidator.isValid("invalid tag!"));
		assertFalse(HashtagValidator.isValid("c++"));
		assertFalse(HashtagValidator.isValid("#java"));
	}
}
