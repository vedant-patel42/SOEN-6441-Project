package controllers;

import play.mvc.Controller;
import play.mvc.Result;

/**
 * The single controller for MAWA, as required by section 5.3 of the project.
 *
 * <p>At this step the controller only serves the search form and echoes back
 * what was typed. No Mastodon call happens yet: that arrives in the next step,
 * at which point these actions become asynchronous and return
 * {@code CompletionStage<Result>} as section 5.5 requires. Returning a plain
 * {@link Result} is correct for now, because nothing here waits on anything.</p>
 *
 * <p>Generated with assistance from Claude (Anthropic), prompt: "minimal Play 3
 * Java controller serving a hashtag search form that echoes the submitted
 * value". Reviewed by the author.</p>
 *
 * @author Vedant Patel
 */
public class MawaController extends Controller {

    /**
     * Shows the empty search form.
     *
     * @return the landing page with a blank hashtag field
     */
    public Result index() {
        return ok(views.html.index.render("", false));
    }

    /**
     * Echoes the submitted hashtag back to the page.
     *
     * <p>Placeholder behaviour. The next step replaces the echo with a real
     * call to the Mastodon tag-timeline endpoint.</p>
     *
     * @param hashtag value typed into the form; empty when nothing was entered
     * @return the landing page, with the submitted value shown back
     */
    public Result search(String hashtag) {
        return ok(views.html.index.render(hashtag, true));
    }
}
