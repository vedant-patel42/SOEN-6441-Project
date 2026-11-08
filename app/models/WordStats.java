package models;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Calculates word frequencies across Mastodon posts.
 *
 * @author Ajita Jane Antony Vincent
 */
public class WordStats {

    /**
     * Calculates word frequencies and sorts them in descending order.
     *
     * @param posts list of retrieved Mastodon posts
     * @return words and their frequencies in descending order
     */
    public Map<String, Long> calculateWordStats(List<Post> posts) {
        if (posts == null || posts.isEmpty()) {
            return Collections.emptyMap();
        }

        return posts.stream()
                .filter(Objects::nonNull)
                .map(Post::getContentText)
                .filter(Objects::nonNull)
                .flatMap(content -> Arrays.stream(
                        content.toLowerCase(Locale.ROOT)
                                .replaceAll("[^\\p{L}\\p{N}\\s]", " ")
                                .split("\\s+")))
                .filter(word -> !word.isBlank())
                .collect(Collectors.groupingBy(
                        Function.identity(),
                        Collectors.counting()))
                .entrySet()
                .stream()
                .sorted(Map.Entry.<String, Long>comparingByValue()
                        .reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (first, second) -> first,
                        LinkedHashMap::new));
    }
}