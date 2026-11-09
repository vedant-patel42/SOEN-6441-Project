package services;

/**
 * Signals that a Mastodon status document could not be mapped to a
 * {@link models.Post}.
 *
 * <p>Thrown only by {@link PostMapper}. It is unchecked because a malformed
 * payload is not something a caller can meaningfully recover from at the point
 * of the call, and because a checked exception could not be thrown from inside
 * the lambdas the asynchronous call chain is built from.
 * {@link PostMapper#toPosts} catches it to skip one bad entry; anything that
 * escapes is turned into a friendly "unexpected response" page with HTTP 502 by
 * the controller (section 5.2).</p>
 *
 * @author Vedant Patel
 */
public class MalformedPostException extends RuntimeException {

    /** Serialisation id; {@link Throwable} is serialisable. */
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message what was wrong with the status document
     */
    public MalformedPostException(String message) {
        super(message);
    }
}
