package services;

import java.util.Map;

public class HtmlTextExtractor {
    private static final String INLINE_TAGS =
            "(?i)</?(?:span|a|em|strong|b|i|u|s|del|ins|sub|sup|code|small|mark)\\b[^>]*>";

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
