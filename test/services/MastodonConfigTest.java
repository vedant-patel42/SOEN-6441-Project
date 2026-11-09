package services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.typesafe.config.Config;
import com.typesafe.config.ConfigFactory;
import org.junit.Test;

/**
 * Unit tests for {@link MastodonConfig}.
 *
 * <p>Designed by partitioning each value the constructor normalises: the
 * instance URL with and without trailing slashes and surrounding whitespace,
 * the token with and without whitespace, and the page size below, inside and
 * above Mastodon's 1..40 range. {@link MastodonConfig#isConfigured()} is partitioned by which
 * of its two operands is empty.</p>
 *
 * <p>The configuration is built from a string rather than from
 * {@code application.conf}, so these tests neither read the developer's
 * environment nor depend on a token being present.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "JUnit tests
 * for a Typesafe Config wrapper that trims values and clamps a page size".
 * Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class MastodonConfigTest {

    /**
     * Builds a configuration from the four Mastodon settings.
     *
     * @param instance    value for {@code mastodon.instance}
     * @param token       value for {@code mastodon.accessToken}
     * @param pageSize    value for {@code mastodon.pageSize}
     * @param timeoutMs   value for {@code mastodon.timeoutMs}
     * @return the parsed configuration
     */
    private static Config config(String instance, String token, int pageSize, int timeoutMs) {
        return ConfigFactory.parseString(
                "mastodon.instance = \"" + instance + "\"\n"
                        + "mastodon.accessToken = \"" + token + "\"\n"
                        + "mastodon.pageSize = " + pageSize + "\n"
                        + "mastodon.timeoutMs = " + timeoutMs + "\n");
    }

    /** Every value is exposed as given when nothing needs normalising. */
    @Test
    public void readsAllFourSettings() {
        MastodonConfig c = new MastodonConfig(
                config("https://mastodon.social", "secret-token", 40, 10000));

        assertEquals("https://mastodon.social", c.getInstance());
        assertEquals("secret-token", c.getAccessToken());
        assertEquals(40, c.getPageSize());
        assertEquals(10000, c.getTimeOutMs());
    }

    /** Partition: one trailing slash on the instance URL is removed. */
    @Test
    public void stripsOneTrailingSlash() {
        assertEquals("https://mastodon.social",
                new MastodonConfig(config("https://mastodon.social/", "t", 40, 10000))
                        .getInstance());
    }

    /**
     * Partition: several trailing slashes, which exercises the loop rather than
     * a single removal.
     */
    @Test
    public void stripsSeveralTrailingSlashes() {
        assertEquals("https://mastodon.social",
                new MastodonConfig(config("https://mastodon.social///", "t", 40, 10000))
                        .getInstance());
    }

    /**
     * Partition: surrounding whitespace, which a value supplied through an
     * environment variable easily acquires.
     *
     * <p>An untrimmed token would be placed verbatim into the
     * {@code Authorization} header and produce an authentication failure that
     * looks like a wrong token rather than a stray character.</p>
     */
    @Test
    public void trimsInstanceAndToken() {
        MastodonConfig c = new MastodonConfig(
                config("  https://mastodon.social  ", "  secret-token  ", 40, 10000));

        assertEquals("https://mastodon.social", c.getInstance());
        assertEquals("secret-token", c.getAccessToken());
    }

    /** Partition: whitespace and a trailing slash together. */
    @Test
    public void trimsBeforeStrippingSlashes() {
        assertEquals("https://mastodon.social",
                new MastodonConfig(config(" https://mastodon.social/ ", "t", 40, 10000))
                        .getInstance());
    }

    /** Partition: a page size inside Mastodon's permitted range is kept. */
    @Test
    public void keepsPageSizeInsideRange() {
        assertEquals(20,
                new MastodonConfig(config("https://x", "t", 20, 10000)).getPageSize());
    }

    /**
     * Partition: a page size above 40 is clamped.
     *
     * <p>Mastodon silently ignores a {@code limit} above 40 for a tag timeline,
     * so clamping here makes section 4.1's cap enforced by our own code rather
     * than by trusting the server.</p>
     */
    @Test
    public void clampsPageSizeAboveForty() {
        assertEquals(40,
                new MastodonConfig(config("https://x", "t", 500, 10000)).getPageSize());
    }

    /** Partition: the upper boundary itself is kept rather than clamped. */
    @Test
    public void keepsPageSizeAtTheUpperBoundary() {
        assertEquals(40,
                new MastodonConfig(config("https://x", "t", 40, 10000)).getPageSize());
    }

    /** Partition: zero is raised to one, since a request for no posts is pointless. */
    @Test
    public void clampsZeroPageSizeToOne() {
        assertEquals(1,
                new MastodonConfig(config("https://x", "t", 0, 10000)).getPageSize());
    }

    /** Partition: a negative page size is also raised to one. */
    @Test
    public void clampsNegativePageSizeToOne() {
        assertEquals(1,
                new MastodonConfig(config("https://x", "t", -5, 10000)).getPageSize());
    }

    /** Partition: the lower boundary itself is kept. */
    @Test
    public void keepsPageSizeAtTheLowerBoundary() {
        assertEquals(1,
                new MastodonConfig(config("https://x", "t", 1, 10000)).getPageSize());
    }

    /** Partition for isConfigured: both values present. */
    @Test
    public void isConfiguredWhenInstanceAndTokenArePresent() {
        assertTrue(new MastodonConfig(config("https://x", "t", 40, 10000)).isConfigured());
    }

    /**
     * Partition for isConfigured: no token, which is the state of a fresh
     * checkout before the environment variables are set.
     */
    @Test
    public void isNotConfiguredWithoutAToken() {
        assertFalse(new MastodonConfig(config("https://x", "", 40, 10000)).isConfigured());
    }

    /**
     * Partition for isConfigured: a token of only whitespace. Trimming makes it
     * empty, so this reaches the same branch as an absent token rather than
     * reporting a configured application that cannot authenticate.
     */
    @Test
    public void isNotConfiguredWithAWhitespaceToken() {
        assertFalse(new MastodonConfig(config("https://x", "   ", 40, 10000)).isConfigured());
    }

    /** Partition for isConfigured: no instance URL, the first operand. */
    @Test
    public void isNotConfiguredWithoutAnInstance() {
        assertFalse(new MastodonConfig(config("", "t", 40, 10000)).isConfigured());
    }
}
