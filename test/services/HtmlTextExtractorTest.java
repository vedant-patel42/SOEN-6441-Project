package services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Unit tests for {@link HtmlTextExtractor}.
 *
 * <p>Designed by partitioning the input domain, as section 5.6 requires:
 * absent input, input with no markup, block elements only, inline elements
 * only, the split-URL and hashtag shapes Mastodon actually produces, each
 * supported entity, and the punctuation that the block-element pass doubles.
 * Every assertion compares the exact expected string rather than merely
 * checking that something non-empty came back, which section 5.6 counts as not
 * written.</p>
 *
 * <p>Three of these tests exist because of behaviour observed in live data
 * rather than imagined: Mastodon splits one link across several
 * {@code <span>} elements, renders a hashtag as {@code #<span>Java</span>}, and
 * emits both {@code <br>} and {@code <br />}. A naive implementation passes
 * every other test here and fails those three.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit tests
 * for a Mastodon HTML-to-text extractor, partitioned by tag kind and entity".
 * Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class HtmlTextExtractorTest {

    /** Partition: null input must not throw. */
    @Test
    public void nullBecomesEmptyString() {
        assertEquals("", HtmlTextExtractor.toPlainText(null));
    }

    /** Partition: empty input, the second operand of the guard. */
    @Test
    public void emptyStringStaysEmpty() {
        assertEquals("", HtmlTextExtractor.toPlainText(""));
    }

    /** Partition: text containing no markup at all passes through unchanged. */
    @Test
    public void plainTextPassesThrough() {
        assertEquals("Java is fun.", HtmlTextExtractor.toPlainText("Java is fun."));
    }

    /**
     * Partition: a closing paragraph tag becomes a sentence boundary.
     *
     * <p>This matters beyond display: the readability scores divide words by
     * sentences, so without this two paragraphs would count as one sentence.</p>
     */
    @Test
    public void closingParagraphBecomesSentenceBoundary() {
        assertEquals("One. Two",
                HtmlTextExtractor.toPlainText("<p>One</p><p>Two"));
    }

    /** Partition: {@code <br>} without a slash, as Mastodon emits it. */
    @Test
    public void breakWithoutSlashBecomesSentenceBoundary() {
        assertEquals("One. Two", HtmlTextExtractor.toPlainText("One<br>Two"));
    }

    /** Partition: {@code <br />} with a slash and a space, also seen in live data. */
    @Test
    public void selfClosingBreakBecomesSentenceBoundary() {
        assertEquals("One. Two", HtmlTextExtractor.toPlainText("One<br />Two"));
    }

    /** Partition: uppercase tags, which federated software may produce. */
    @Test
    public void tagMatchingIsCaseInsensitive() {
        assertEquals("One. Two", HtmlTextExtractor.toPlainText("One<BR>Two"));
    }

    /**
     * Partition: a link split across several inline elements.
     *
     * <p>Mastodon writes a URL as three {@code <span>} elements so the display
     * can truncate the middle. Inline elements must therefore be removed
     * without substituting anything, or one URL becomes three nonsense
     * tokens.</p>
     */
    @Test
    public void splitUrlIsReassembled() {
        String html = "<span class=\"invisible\">https://</span>"
                + "<span class=\"ellipsis\">example.com/jobs/llm-java-dev</span>"
                + "<span class=\"invisible\">eloper-20442</span>";

        assertEquals("https://example.com/jobs/llm-java-developer-20442",
                HtmlTextExtractor.toPlainText(html));
    }

    /** Partition: a hashtag, which Mastodon renders with the word inside a span. */
    @Test
    public void hashtagStaysJoinedToItsHash() {
        String html = "<a href=\"/tags/java\" class=\"mention hashtag\">#<span>Java</span></a>";

        assertEquals("#Java", HtmlTextExtractor.toPlainText(html));
    }

    /** Partition: an inline element wrapping ordinary words leaves no gap. */
    @Test
    public void inlineEmphasisLeavesNoExtraSpace() {
        assertEquals("very important",
                HtmlTextExtractor.toPlainText("<em>very</em> <strong>important</strong>"));
    }

    /**
     * Partition: a block-level element that is not a paragraph or a break.
     * Those are replaced by a space, not by a sentence boundary.
     */
    @Test
    public void otherBlockElementsBecomeASpace() {
        assertEquals("One Two",
                HtmlTextExtractor.toPlainText("<blockquote>One</blockquote><div>Two</div>"));
    }

    /** Partition: each supported entity is decoded. */
    @Test
    public void entitiesAreDecoded() {
        assertEquals("a & b < c > d \" e ' f ' g h",
                HtmlTextExtractor.toPlainText(
                        "a &amp; b &lt; c &gt; d &quot; e &apos; f &#39; g&nbsp;h"));
    }

    /**
     * Partition: {@code &hellip;}, which decodes to three dots and is then
     * shortened to two by the doubled-punctuation cleanup.
     *
     * <p>This test records a known cosmetic quirk rather than asserting ideal
     * behaviour. The cleanup pass exists to repair the {@code ".."} that the
     * paragraph-boundary pass creates from a sentence already ending in a full
     * stop, and it cannot distinguish that from a genuine ellipsis. The effect
     * is limited to one dot in displayed text: the readability measures count a
     * run of terminators once, so {@code ".."} and {@code "..."} are identical
     * to the scoring, and repairing it would mean tracking which dots the
     * extractor itself inserted.</p>
     */
    @Test
    public void ellipsisEntityIsShortenedByTheCleanupPass() {
        assertEquals("wait..", HtmlTextExtractor.toPlainText("wait&hellip;"));
    }

    /**
     * Partition: a sentence already ending in a full stop before {@code </p>}.
     * The boundary pass would otherwise leave {@code ".."}.
     */
    @Test
    public void doubledFullStopIsCollapsed() {
        assertEquals("Java is fun.", HtmlTextExtractor.toPlainText("<p>Java is fun.</p>"));
    }

    /**
     * Partition: a sentence ending in a question or exclamation mark before
     * {@code </p>}, which would otherwise read {@code "fun?."}.
     */
    @Test
    public void questionMarkIsNotFollowedByAFullStop() {
        assertEquals("Is Java fun?", HtmlTextExtractor.toPlainText("<p>Is Java fun?</p>"));
        assertEquals("Java is fun!", HtmlTextExtractor.toPlainText("<p>Java is fun!</p>"));
    }

    /** Runs of whitespace introduced by tag removal are collapsed to one space. */
    @Test
    public void whitespaceIsCollapsed() {
        assertEquals("One Two",
                HtmlTextExtractor.toPlainText("<div>One</div>   \n  <div>Two</div>"));
    }

    /**
     * No markup survives a fragment with attributes, including a link with
     * several of them, which is the shape Mastodon actually emits.
     *
     * <p>The extractor is regular-expression based, so it assumes well-formed
     * markup where a literal {@code <} inside an attribute value is escaped as
     * {@code &lt;}. Mastodon sanitises its own output, so that assumption holds
     * for the input this class receives.</p>
     */
    @Test
    public void noMarkupSurvives() {
        String out = HtmlTextExtractor.toPlainText(
                "<p>Hello <a href=\"http://x\" rel=\"nofollow noopener\" "
                        + "translate=\"no\">world</a></p>");

        assertFalse(out.contains("<"));
        assertFalse(out.contains(">"));
        assertEquals("Hello world.", out);
    }

    /**
     * Non-Latin content passes through untouched, with the paragraph boundary
     * supplying the sentence-ending full stop the source text lacks.
     */
    @Test
    public void nonLatinTextIsPreserved() {
        assertEquals("Привет мир.", HtmlTextExtractor.toPlainText("<p>Привет мир</p>"));
    }
}
