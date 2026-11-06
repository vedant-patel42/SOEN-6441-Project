package models;

import services.analysis.ReadabilityScore;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Everything the search results page needs in order to render.
 *
 * @author Vedant Patel
 */
public class SearchViewModel {
    private final String hashtag;

    private final List<Post> posts;

    private final ReadabilityScore overviewReadability;

    private final Map<String, ReadabilityScore> postReadability;

    public SearchViewModel(String hashtag,
                           List<Post> posts,
                           ReadabilityScore overviewReadability,
                           Map<String, ReadabilityScore> postReadability) {
        this.hashtag = (hashtag == null) ? "" : hashtag;
        this.posts = (posts == null) ? Collections.emptyList() : List.copyOf(posts);
        this.overviewReadability = (overviewReadability == null)
                ? ReadabilityScore.EMPTY
                : overviewReadability;
        this.postReadability = (postReadability == null)
                ? Collections.emptyMap()
                : Map.copyOf(postReadability);
    }

    public String getHashtag() {
        return hashtag;
    }

    public List<Post> getPosts() {
        return posts;
    }

    public boolean isEmpty() {
        return posts.isEmpty();
    }

    public ReadabilityScore getOverviewReadability() {
        return overviewReadability;
    }

    public ReadabilityScore readabilityOf(String postId) {
        return postReadability.getOrDefault(postId, ReadabilityScore.EMPTY);
    }
}
