package md.dankert.dankertcraft.ui;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MarkdownRendererTest {
    @Test
    public void preservesMarkdownAndHtmlStructuresAndRelativeImageDimensions() {
        String source = "**Bold** and <em>HTML</em>\n\n"
                + "<p><a href=\"/project/sample\"><img src=\"images/shot.png\" alt=\"shot\" width=\"96\" height=\"48\"></a></p>\n\n"
                + "<details><summary>More</summary><p>Nested details</p></details>";
        String html = MarkdownRenderer.toSafeHtml(source, "https://modrinth.com/mod/sample");
        assertTrue(html.contains("<strong>Bold</strong>"));
        assertTrue(html.contains("<em>HTML</em>"));
        assertTrue("Missing image link in sanitized HTML: " + html, html.contains("project/sample"));
        assertTrue(html.contains("shot.png"));
        assertTrue(html.contains("width=\"96\""));
        assertTrue(html.contains("height=\"48\""));
        assertTrue(html.contains("<details>"));
        String tableHtml = MarkdownRenderer.toSafeHtml("| Name | Value |\n| --- | --- |\n| a | b |", "https://modrinth.com/");
        assertTrue("Table missing: " + tableHtml, tableHtml.contains("table"));
    }

    @Test
    public void stripsUnsafeUrlsAndDoesNotConvertHtmlThroughMarkdownText() {
        String source = "<p>First&nbsp;paragraph</p><p><a href=\"javascript:alert(1)\">unsafe</a></p>";
        String html = MarkdownRenderer.toSafeHtml(source, "https://modrinth.com/");
        assertTrue(html.contains("First") && html.contains("paragraph"));
        assertTrue(html.contains("unsafe</a>") || html.contains(">unsafe<"));
        assertFalse(html.toLowerCase().contains("javascript:"));
    }

    @Test
    public void boundsVeryLargeInput() {
        String html = MarkdownRenderer.toSafeHtml("x".repeat(MarkdownRenderer.MAX_INPUT_LENGTH + 50), "https://modrinth.com/");
        assertTrue(html.length() <= MarkdownRenderer.MAX_INPUT_LENGTH + 100);
    }

    @Test
    public void preservesTaskListCheckboxes() {
        String html = MarkdownRenderer.toSafeHtml("- [x] Done\n- [ ] Pending", "https://modrinth.com/");
        assertTrue(html.contains("type=\"checkbox\""));
        assertTrue(html.contains("checked"));
    }

    @Test
    public void supportsListsTasksDetailsAndLooseListDomTraversal() {
        String source = "- bullet one\n- bullet two\n  - nested bullet\n\n"
                + "1. numbered one\n2. numbered two\n\n"
                + "- [x] completed task\n\n  Paragraph inside the completed item.\n\n"
                + "- [ ] pending task\n\n  Another paragraph inside the pending item.\n\n"
                + "<details><summary>More information</summary><p>Hidden details content</p></details>";

        String html = MarkdownRenderer.toSafeHtml(source, "https://modrinth.com/mod/sample");
        Document document = Jsoup.parseBodyFragment(html);
        assertTrue("Expected unordered list", document.select("ul").size() >= 1);
        assertTrue("Expected ordered list", document.select("ol").size() >= 1);
        assertTrue("Expected nested list", document.select("li ul li").size() >= 1);
        assertTrue("Expected both task checkboxes", document.select("input[type=checkbox]").size() == 2);
        assertTrue("Expected loose-list paragraphs", document.select("li > p").size() >= 2);
        Element details = document.selectFirst("details");
        assertNotNull("Expected details element", details);
        assertNotNull("Summary must be found among direct children", MarkdownRenderer.directChild(details, "summary", null));

        List<Element> checkboxes = new ArrayList<>();
        for (Element item : document.select("li")) {
            Element checkbox = MarkdownRenderer.taskCheckbox(item);
            if (checkbox != null) checkboxes.add(checkbox);
        }
        assertTrue("Task checkboxes must be found, including loose list items", checkboxes.size() == 2);
        assertTrue("Checked task must preserve its state", checkboxes.stream().anyMatch(element -> element.hasAttr("checked")));
        assertTrue("Loose list description must survive", html.contains("Another paragraph inside the pending item."));
    }

    @Test
    public void findsLooseTaskCheckboxInFirstParagraphWithoutMatchingNestedInputs() {
        Document document = Jsoup.parseBodyFragment("<ul><li><p><input type='checkbox' checked>Task</p>"
                + "<p><input type='checkbox'>Not the task checkbox</p></li></ul>");
        Element item = document.selectFirst("li");
        Element checkbox = MarkdownRenderer.taskCheckbox(item);
        assertNotNull(checkbox);
        assertTrue(checkbox.hasAttr("checked"));
        assertNull(MarkdownRenderer.directChild(item, "input", "checkbox"));
    }

    @Test
    public void preservesCenteredImageLinksAndAlignmentForBadgeGroups() {
        String html = MarkdownRenderer.toSafeHtml("<div align=\"center\"><a href=\"/one\"><img src=\"one.svg\" alt=\"one\"></a>"
                + "<a href=\"/two\"><img src=\"two.svg\" alt=\"two\"></a></div>", "https://modrinth.com/mod/sample");
        Document document = Jsoup.parseBodyFragment(html);
        Element centered = document.selectFirst("div[align=center]");
        assertNotNull("Alignment must survive sanitizing", centered);
        assertTrue("Both image links must remain adjacent in one container", centered.select("a > img").size() == 2);
        assertTrue(html.contains("href=\"https://modrinth.com/one\"") || html.contains("href=\"/one\""));
    }

    @Test
    public void preservesInlineLinksMultilinePreAndRepeatedBreaks() {
        String source = "<p>Read <a href=\"/guide\">the guide</a> now.</p>\n\n"
                + "<pre>first line\nsecond line\nthird line</pre>\n\n"
                + "<p>before<br><br>after</p>";
        String html = MarkdownRenderer.toSafeHtml(source, "https://modrinth.com/mod/sample");
        Document document = Jsoup.parseBodyFragment(html);
        assertTrue("Inline anchor should remain in paragraph", document.select("p a[href]").size() == 1);
        assertTrue("Preformatted newlines should survive", document.selectFirst("pre").wholeText().contains("first line\nsecond line\nthird line"));
        assertTrue("Repeated line breaks should survive", document.select("p br").size() == 2);
    }
}
