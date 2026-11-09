package services;

import java.util.Map;

/**
 * Converts the HTML fragment Mastodon returns in a status {@code content} field
 * into plain readable text.
 *
 * <p>Mastodon never returns a whole HTML document, only a small fragment built
 * from {@code <p>}, {@code <br>}, {@code <a>} and {@code <span>} elements.
 * Section 4.2 requires the post body to be shown as readable text rather than
 * raw markup, and the readability scores would be meaningless if tag names were
 * counted as words.</p>
 *
 * <p>A hand-written extractor is used instead of a third-party HTML parser so
 * that the two behaviours that actually matter here are explicit and directly
 * unit-testable: block elements become sentence boundaries, and inline elements
 * vanish without leaving a space behind.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "Java utility
 * converting a Mastodon status content fragment to plain text, keeping split
 * URLs and hashtags intact". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class HtmlTextExtractor {

    /**
     * Inline elements Mastodon uses inside a status body. These are removed
     * without substituting a space; see {@link #toPlainText(String)}.
     */
    private static final String INLINE_TAGS =
            "(?i)</?(?:span|a|em|strong|b|i|u|s|del|ins|sub|sup|code|small|mark)\\b[^>]*>";

    /** The HTML entities that occur in practice in Mastodon content. */
    private static final Map<String, String> ENTITIES = Map.of(
            "&amp;", "&",
            "&lt;", "<",
            "&gt;", ">",
            "&quot;", "\"",
            "&apos;", "'",
            "&#39;", "'",
            "&nbsp;", " ",
            "&hellip;", "..."
    );

    /**
     * Strips markup from a Mastodon content fragment.
     *
     * <p>The passes run in a fixed order, and the order matters:</p>
     * <ol>
     *   <li>{@code </p>} and {@code <br>} become a full stop and a space,
     *       because a paragraph break is a sentence break. Without this, two
     *       paragraphs would count as one very long sentence and the readability
     *       scores computed from this text would be badly skewed.</li>
     *   <li>Inline elements are removed with <strong>no</strong> substitution.
     *       Mastodon splits a single link across several {@code <span>}
     *       elements to support display truncation, for example
     *       {@code <span class="invisible">https://</span>}
     *       {@code <span class="ellipsis">example.com/a-long-pa</span>}
     *       {@code <span class="invisible">th</span>}, and renders a hashtag as
     *       {@code #<span>Java</span>}. Substituting a space here would break
     *       one URL into several nonsense tokens and separate a hashtag from its
     *       '#'.</li>
     *   <li>Any remaining tag is block-level, so a space is the safe
     *       substitution.</li>
     *   <li>Entities are decoded, whitespace is collapsed, and punctuation
     *       doubled by pass 1 - {@code "wird?."} - is repaired.</li>
     * </ol>
     *
     * @param html raw content fragment from Mastodon, may be {@code null}
     * @return plain text with collapsed whitespace, never {@code null}
     */
    public static String toPlainText(String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }

        String text = html;

        text = text.replaceAll("(?i)</p\\s*>", ". ");
        text = text.replaceAll("(?i)<br\\s*/?>", ". ");

        text = text.replaceAll(INLINE_TAGS, "");

        text = text.replaceAll("<[^>]*>", " ");

        for (Map.Entry<String, String> entity : ENTITIES.entrySet()) {
            text = text.replace(entity.getKey(), entity.getValue());
        }

        text = text.replaceAll("\\s+", " ").trim();

        text = text.replaceAll("\\s*\\.\\s*\\.", ".");
        text = text.replaceAll("([!?])\\s*\\.", "$1");

        return text.trim();
    }
}
