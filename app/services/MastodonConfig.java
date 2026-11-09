package services;

import com.typesafe.config.Config;

import javax.inject.Inject;
import javax.inject.Singleton;

/**
 * Typed access to the {@code mastodon} settings in {@code application.conf}.
 *
 * <p>Section 3 forbids any access token in the source code, so the instance URL
 * and the token are resolved from the environment variables
 * {@code MASTODON_INSTANCE} and {@code MASTODON_ACCESS_TOKEN} through HOCON's
 * optional environment-variable override. This class is the only place in the application
 * that reads them, which keeps the credential out of every other component and
 * makes it trivial to substitute a fake configuration in a unit test.</p>
 *
 * <p>{@code @Singleton} tells Guice to create one instance and reuse it, rather
 * than re-reading the configuration on every request.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "Play Java
 * singleton exposing typed Mastodon configuration read from environment
 * variables". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
@Singleton
public class MastodonConfig {

    /** Smallest number of statuses worth requesting. */
    private static final int MIN_PAGE_SIZE = 1;

    /** Largest number of statuses Mastodon will return for a tag timeline. */
    private static final int MAX_PAGE_SIZE = 40;

    /** Bearer token carrying at least the {@code read:statuses} scope. */
    private final String accessToken;

    /** Base URL of the Mastodon instance, with no trailing slash. */
    private final String instance;

    /** Statuses requested per page, always between 1 and 40. */
    private final int pageSize;

    /** Request timeout in milliseconds. */
    private final int timeOutMs;

    /**
     * Reads the Mastodon settings from the application configuration.
     *
     * <p>Both strings are trimmed. A value supplied through an environment
     * variable easily acquires a trailing space or newline, and an untrimmed
     * token would be placed verbatim into the {@code Authorization} header,
     * producing an authentication failure that looks like a wrong token rather
     * than a stray character.</p>
     *
     * <p>Trailing slashes are stripped from the instance URL so that request
     * URLs cannot end up containing {@code //api/v1/...}, and the page size is
     * clamped to 1..40: Mastodon silently ignores a {@code limit} above 40, and
     * a non-positive limit would make the application issue a pointless
     * request (section 4.1).</p>
     *
     * @param config the Play application configuration, supplied by Guice
     */
    @Inject
    public MastodonConfig(Config config) {
        String rawURI = config.getString("mastodon.instance").trim();
        while (rawURI.endsWith("/")) {
            rawURI = rawURI.substring(0, rawURI.length() - 1);
        }
        this.instance = rawURI;
        this.accessToken = config.getString("mastodon.accessToken").trim();
        this.pageSize = Math.max(MIN_PAGE_SIZE,
                Math.min(MAX_PAGE_SIZE, config.getInt("mastodon.pageSize")));
        this.timeOutMs = config.getInt("mastodon.timeoutMs");
    }

    /**
     * Returns the base URL of the Mastodon instance.
     *
     * @return the instance URL, with no trailing slash
     */
    public String getInstance() {
        return instance;
    }

    /**
     * Returns the bearer token used to authorise API requests.
     *
     * @return the access token; empty when none has been configured
     */
    public String getAccessToken() {
        return accessToken;
    }

    /**
     * Returns how many statuses to request per page.
     *
     * @return the page size, always between 1 and 40
     */
    public int getPageSize() {
        return pageSize;
    }

    /**
     * Returns the request timeout.
     *
     * @return the timeout in milliseconds
     */
    public int getTimeOutMs() {
        return timeOutMs;
    }

    /**
     * Reports whether the application has everything it needs to call Mastodon.
     *
     * <p>The controller checks this before searching, so that a missing token
     * produces a clear message naming the two environment variables rather than
     * an authentication failure from the remote server (section 5.2).</p>
     *
     * @return {@code true} when both an instance URL and a token are present
     */
    public boolean isConfigured() {
        return !instance.isEmpty() && !accessToken.isEmpty();
    }
}
