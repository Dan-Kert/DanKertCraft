package md.dankert.dankertcraft.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Cursor;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TitledPane;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.scene.text.TextAlignment;
import md.dankert.dankertcraft.utils.LogService;
import org.commonmark.Extension;
import org.commonmark.ext.autolink.AutolinkExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.Jsoup;
import org.jsoup.safety.Cleaner;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** Converts bounded CommonMark/HTML project descriptions into safe JavaFX nodes. */
public final class MarkdownRenderer {
    public static final int MAX_INPUT_LENGTH = 500_000;
    private static final int MAX_DOM_NODES = 10_000;
    private static final int MAX_DEPTH = 40;
    private static final Set<String> INLINE_TAGS = Set.of("a", "img", "span", "strong", "em", "b", "i", "u", "code", "br", "small", "sub", "sup", "kbd", "input", "mark", "del", "s", "strike");
        private static final List<Extension> EXTENSIONS = List.of(
                TablesExtension.create(), StrikethroughExtension.create(), AutolinkExtension.create(), TaskListItemsExtension.create());
        private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();
        private static final HtmlRenderer HTML = HtmlRenderer.builder().extensions(EXTENSIONS)
            .escapeHtml(false).sanitizeUrls(true).build();
    private static final Safelist SAFE = Safelist.relaxed()
            .addTags("details", "summary", "del", "s", "input", "hr", "center", "kbd", "mark")
            .addAttributes(":all", "class", "title")
            .addAttributes(":all", "align")
            .addAttributes("a", "href")
            .addAttributes("img", "src", "alt", "width", "height")
            .addAttributes("ol", "start")
            .addAttributes("input", "type", "checked", "disabled")
            .addProtocols("a", "href", "http", "https", "mailto")
            .addProtocols("img", "src", "http", "https");

    @FunctionalInterface
    public interface ImageFactory {
        Node create(String source, String alt, int width, int height, String linkTarget);
    }

    private final ImageFactory images;
    private final Consumer<String> openLink;

    public MarkdownRenderer(ImageFactory images, Consumer<String> openLink) {
        this.images = images;
        this.openLink = openLink;
    }

    public VBox render(String source, String baseUrl) {
        try {
            VBox result = new VBox(8);
            result.getStyleClass().add("mods-markdown");
            if (source == null || source.isBlank()) return result;
            String bounded = source.length() > MAX_INPUT_LENGTH ? source.substring(0, MAX_INPUT_LENGTH) : source;
            if (source.length() > MAX_INPUT_LENGTH) LogService.warn("[MarkdownRenderer] Описание Modrinth обрезано по лимиту входных данных");
            String html = HTML.render(PARSER.parse(bounded));
            String safeBase = validBase(baseUrl);
            Document document = Jsoup.parseBodyFragment(html, safeBase);
            document.outputSettings().prettyPrint(false);
            Document safe = new Cleaner(SAFE).clean(document);
            Counter counter = new Counter();
            renderBlocks(safe.body(), result, safeBase, 0, counter);
            if (counter.limited) LogService.warn("[MarkdownRenderer] Достигнут лимит DOM для описания Modrinth");
            return result;
        } catch (RuntimeException error) {
            warnOnce(new Counter(), error);
            VBox result = new VBox(8);
            result.getStyleClass().add("mods-markdown");
            Label message = new Label("Не удалось отобразить описание");
            message.getStyleClass().add("mods-markdown-paragraph");
            Button open = new Button("Открыть на Modrinth");
            open.setOnAction(event -> openLink.accept(validBase(baseUrl)));
            result.getChildren().addAll(message, open);
            return result;
        }
    }

    /** Testable sanitized HTML boundary; rendering never parses HTML back into Markdown. */
    public static String toSafeHtml(String source, String baseUrl) {
        if (source == null || source.isBlank()) return "";
        String bounded = source.length() > MAX_INPUT_LENGTH ? source.substring(0, MAX_INPUT_LENGTH) : source;
        String html = HTML.render(PARSER.parse(bounded));
        String base = validBase(baseUrl);
        Document document = Jsoup.parseBodyFragment(html, base);
        document.outputSettings().prettyPrint(false);
        return new Cleaner(SAFE).clean(document).body().html();
    }

    private void renderBlocks(Element parent, VBox target, String baseUrl, int depth, Counter counter) {
        if (!withinLimit(parent, depth, counter)) return;
        List<org.jsoup.nodes.Node> inlineNodes = new ArrayList<>();
        for (org.jsoup.nodes.Node child : parent.childNodes()) {
            try {
                if (!(child instanceof Element element)) {
                    if (child instanceof org.jsoup.nodes.TextNode) inlineNodes.add(child);
                    continue;
                }
                String tag = element.normalName();
                if (INLINE_TAGS.contains(tag)) {
                    inlineNodes.add(element);
                    continue;
                }
                flushInline(inlineNodes, parent, target, baseUrl, depth + 1, counter, "mods-markdown-paragraph");
                inlineNodes.clear();
                switch (tag) {
                    case "ul", "ol" -> target.getChildren().add(renderList(element, baseUrl, depth + 1, counter));
                    case "blockquote" -> {
                        VBox quote = new VBox(6);
                        quote.getStyleClass().add("mods-markdown-quote");
                        renderBlocks(element, quote, baseUrl, depth + 1, counter);
                        if (!quote.getChildren().isEmpty()) target.getChildren().add(quote);
                    }
                    case "pre" -> {
                        String value = element.wholeText();
                        if (value.endsWith("\n")) value = value.substring(0, value.length() - 1);
                        addCode(target, value);
                    }
                    case "hr" -> target.getChildren().add(new Separator());
                    case "table" -> target.getChildren().add(renderTable(element, baseUrl, depth + 1, counter));
                    case "details" -> {
                        Element summary = directChild(element, "summary", null);
                        VBox content = new VBox(8);
                        renderBlocks(element, content, baseUrl, depth + 1, counter);
                        TitledPane pane = new TitledPane(summary == null ? "Details" : summary.text(), content);
                        pane.setExpanded(element.hasAttr("open"));
                        target.getChildren().add(pane);
                    }
                    case "summary" -> { }
                    case "p" -> renderInlineContainer(element, target, baseUrl, depth + 1, counter, "mods-markdown-paragraph");
                    case "h1", "h2", "h3", "h4", "h5", "h6" -> renderInlineContainer(element, target, baseUrl, depth + 1, counter, "mods-markdown-heading", "mods-markdown-" + tag);
                    default -> renderBlocks(element, target, baseUrl, depth + 1, counter);
                }
            } catch (RuntimeException error) {
                warnOnce(counter, error);
                String plain = child instanceof Element element ? element.text()
                        : child instanceof org.jsoup.nodes.TextNode text ? text.getWholeText() : "";
                addParagraph(target, plain);
            }
        }
        flushInline(inlineNodes, parent, target, baseUrl, depth + 1, counter, "mods-markdown-paragraph");
    }

    private void renderInlineContainer(Element element, VBox target, String baseUrl, int depth, Counter counter, String... classes) {
        List<org.jsoup.nodes.Node> nodes = new ArrayList<>(element.childNodes());
        flushInline(nodes, element, target, baseUrl, depth, counter, classes);
    }

    private void flushInline(List<org.jsoup.nodes.Node> nodes, Element context, VBox target, String baseUrl,
                             int depth, Counter counter, String... classes) {
        trimInlineEdges(nodes);
        if (nodes.isEmpty()) return;
        boolean centered = isCentered(context);
        if (imageOnly(nodes)) {
            FlowPane flow = new FlowPane(8, 8);
            flow.getStyleClass().add("mods-markdown-badges");
            if (centered) flow.setAlignment(Pos.TOP_CENTER);
            for (org.jsoup.nodes.Node node : nodes) addImageOnly(node, flow, baseUrl, null);
            target.getChildren().add(flow);
            return;
        }
        TextFlow flow = new TextFlow();
        if (centered) flow.setTextAlignment(TextAlignment.CENTER);
        for (org.jsoup.nodes.Node node : nodes) appendInline(flow, node, baseUrl, null, depth, counter);
        if (!hasVisibleInline(flow)) return;
        flow.getStyleClass().addAll(classes);
        target.getChildren().add(flow);
    }

    private static void trimInlineEdges(List<org.jsoup.nodes.Node> nodes) {
        while (!nodes.isEmpty() && isEmptyInlineEdge(nodes.get(0))) nodes.remove(0);
        while (!nodes.isEmpty() && isEmptyInlineEdge(nodes.get(nodes.size() - 1))) nodes.remove(nodes.size() - 1);
    }

    private static boolean isEmptyInlineEdge(org.jsoup.nodes.Node node) {
        return node instanceof org.jsoup.nodes.TextNode text && text.text().isBlank()
                || node instanceof Element element && element.normalName().equals("br");
    }

    private static boolean isCentered(Element element) {
        for (Element current = element; current != null; current = current.parent()) {
            if (current.normalName().equals("center") || current.attr("align").equalsIgnoreCase("center")) return true;
        }
        return false;
    }

    private VBox renderList(Element list, String baseUrl, int depth, Counter counter) {
        VBox result = new VBox(5);
        result.getStyleClass().add("mods-markdown-list");
        int index = parseInt(list.attr("start"), 1);
        for (Element item : list.children()) {
            if (!item.normalName().equals("li")) continue;
            Element checkbox = taskCheckbox(item);
            VBox body = new VBox(4);
            for (org.jsoup.nodes.Node child : item.childNodes()) {
                if (child == checkbox) continue;
                if (checkbox != null && child instanceof Element paragraph && paragraph.normalName().equals("p")
                        && directChild(paragraph, "input", "checkbox") == checkbox) {
                    Element paragraphWithoutCheckbox = paragraph.clone();
                    directChild(paragraphWithoutCheckbox, "input", "checkbox").remove();
                    if (!paragraphWithoutCheckbox.text().isBlank()) {
                        TextFlow line = inline(paragraphWithoutCheckbox, baseUrl, null, depth + 1, counter);
                        if (hasVisibleInline(line)) body.getChildren().add(line);
                    }
                    continue;
                }
                if (child instanceof Element element && (element.normalName().equals("ul") || element.normalName().equals("ol"))) {
                    body.getChildren().add(renderList(element, baseUrl, depth + 1, counter));
                } else if (child instanceof Element element && isBlock(element.normalName())) {
                    renderBlocks(element.parent() == item ? singleton(element) : element, body, baseUrl, depth + 1, counter);
                } else if (child instanceof org.jsoup.nodes.TextNode text && !text.text().isBlank()) {
                    TextFlow line = new TextFlow(new Text(text.text()));
                    line.getStyleClass().add("mods-markdown-paragraph"); body.getChildren().add(line);
                } else if (child instanceof Element element) {
                    TextFlow line = inline(element, baseUrl, null, depth + 1, counter);
                    if (hasVisibleInline(line)) body.getChildren().add(line);
                }
            }
            Label marker = checkbox == null ? new Label(list.normalName().equals("ol") ? (index++) + "." : "•") : new Label("");
            marker.getStyleClass().add("mods-markdown-list-marker");
            HBox row;
            if (checkbox != null) {
                CheckBox check = new CheckBox(); check.setSelected(checkbox.hasAttr("checked")); check.setDisable(true);
                row = new HBox(8, check, body);
            } else row = new HBox(8, marker, body);
            row.setAlignment(Pos.TOP_LEFT); result.getChildren().add(row);
        }
        return result;
    }

    private static boolean hasVisibleInline(TextFlow flow) {
        return flow.getChildren().stream().anyMatch(node -> !(node instanceof Text text) || !text.getText().isBlank());
    }

    private static Element singleton(Element element) {
        Element holder = new Element("body"); holder.appendChild(element.clone()); return holder;
    }

    static Element directChild(Element parent, String tag, String type) {
        for (Element child : parent.children()) {
            if (!child.normalName().equals(tag)) continue;
            if (type == null || type.equalsIgnoreCase(child.attr("type"))) return child;
        }
        return null;
    }

    static Element taskCheckbox(Element item) {
        Element checkbox = directChild(item, "input", "checkbox");
        if (checkbox != null) return checkbox;
        Element paragraph = directChild(item, "p", null);
        return paragraph == null ? null : directChild(paragraph, "input", "checkbox");
    }

    private static void warnOnce(Counter counter, RuntimeException error) {
        String cause = error.getClass().getName() + ": " + String.valueOf(error.getMessage()).replaceAll("[\\r\\n]+", " ");
        if (counter.warnedCauses.add(cause)) LogService.warn("[MarkdownRenderer] Не удалось отобразить блок описания Modrinth: " + cause);
    }

    private GridPane renderTable(Element table, String baseUrl, int depth, Counter counter) {
        GridPane grid = new GridPane(); grid.getStyleClass().add("mods-markdown-table");
        int rowIndex = 0;
        for (Element row : table.select("tr")) {
            int column = 0;
            for (Element cell : row.children()) {
                if (!cell.normalName().equals("th") && !cell.normalName().equals("td")) continue;
                VBox content = new VBox();
                content.getStyleClass().add("mods-markdown-table-cell");
                renderBlocks(cell, content, baseUrl, depth + 1, counter);
                grid.add(content, column++, rowIndex);
            }
            rowIndex++;
        }
        return grid;
    }

    private TextFlow inline(Element parent, String baseUrl, String linkTarget, int depth, Counter counter) {
        TextFlow flow = new TextFlow();
        if (!withinLimit(parent, depth, counter)) return flow;
        for (org.jsoup.nodes.Node child : parent.childNodes()) appendInline(flow, child, baseUrl, linkTarget, depth + 1, counter);
        return flow;
    }

    private void appendInline(TextFlow flow, org.jsoup.nodes.Node node, String baseUrl, String linkTarget, int depth, Counter counter) {
        if (!withinLimit(node, depth, counter)) return;
        if (node instanceof org.jsoup.nodes.TextNode text) {
            String value = text.text();
            if (!value.isEmpty()) {
                String original = text.getWholeText();
                boolean leadingSpace = !original.isEmpty() && Character.isWhitespace(original.charAt(0));
                boolean trailingSpace = !original.isEmpty() && Character.isWhitespace(original.charAt(original.length() - 1));
                if (leadingSpace && !flow.getChildren().isEmpty() && !endsInWhitespace(flow.getChildren().get(flow.getChildren().size() - 1))) {
                    flow.getChildren().add(linkText(" ", linkTarget));
                }
                flow.getChildren().add(linkText(value, linkTarget));
                if (trailingSpace && node.nextSibling() != null) flow.getChildren().add(linkText(" ", linkTarget));
            }
            return;
        }
        if (!(node instanceof Element element)) return;
        String tag = element.normalName();
        if (tag.equals("br")) { flow.getChildren().add(new Text("\n")); return; }
        if (tag.equals("img")) {
            Node image = images.create(resolve(element.attr("src"), baseUrl), element.attr("alt"), parseInt(element.attr("width"), 0), parseInt(element.attr("height"), 0), null);
            makeClickable(image, linkTarget);
            flow.getChildren().add(image);
            return;
        }
        if (tag.equals("a")) {
            String address = safeLink(resolve(element.attr("href"), baseUrl));
            for (org.jsoup.nodes.Node child : element.childNodes()) appendInline(flow, child, baseUrl, address, depth + 1, counter);
            return;
        }
        if (tag.equals("input") && "checkbox".equalsIgnoreCase(element.attr("type"))) {
            CheckBox check = new CheckBox(); check.setSelected(element.hasAttr("checked")); check.setDisable(true); flow.getChildren().add(check); return;
        }
        if (tag.equals("code")) {
            Text code = linkText(element.text(), linkTarget);
            code.getStyleClass().add("mods-code"); flow.getChildren().add(code); return;
        }
        int start = flow.getChildren().size();
        for (org.jsoup.nodes.Node child : element.childNodes()) appendInline(flow, child, baseUrl, linkTarget, depth + 1, counter);
        String style = switch (tag) { case "strong", "b" -> "mods-markdown-bold"; case "em", "i" -> "mods-markdown-italic"; case "del", "s", "strike" -> "mods-markdown-strike"; default -> null; };
        if (style != null) for (int i = start; i < flow.getChildren().size(); i++) flow.getChildren().get(i).getStyleClass().add(style);
    }

    private Text linkText(String value, String linkTarget) {
        Text text = new Text(value);
        if (linkTarget != null) {
            text.getStyleClass().add("mods-markdown-link-text");
            text.setCursor(Cursor.HAND);
            text.setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY) openLink.accept(linkTarget);
            });
        }
        return text;
    }

    private static boolean endsInWhitespace(Node node) {
        return node instanceof Text text && !text.getText().isEmpty()
                && Character.isWhitespace(text.getText().charAt(text.getText().length() - 1));
    }

    private void makeClickable(Node node, String linkTarget) {
        if (node == null || linkTarget == null) return;
        node.setCursor(Cursor.HAND);
        node.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) openLink.accept(linkTarget);
        });
    }

    private void addImageOnly(org.jsoup.nodes.Node node, FlowPane flow, String baseUrl, String linkTarget) {
        if (node instanceof org.jsoup.nodes.TextNode) return;
        if (!(node instanceof Element element)) return;
        if (element.normalName().equals("img")) {
            Node image = images.create(resolve(element.attr("src"), baseUrl), element.attr("alt"),
                    parseInt(element.attr("width"), 0), parseInt(element.attr("height"), 0), null);
            makeClickable(image, linkTarget);
            flow.getChildren().add(image);
            return;
        }
        String nestedLink = element.normalName().equals("a") ? safeLink(resolve(element.attr("href"), baseUrl)) : linkTarget;
        for (org.jsoup.nodes.Node child : element.childNodes()) addImageOnly(child, flow, baseUrl, nestedLink);
    }

    private static boolean imageOnly(List<org.jsoup.nodes.Node> nodes) {
        boolean foundImage = false;
        for (org.jsoup.nodes.Node node : nodes) {
            if (node instanceof org.jsoup.nodes.TextNode text) {
                if (!text.text().isBlank()) return false;
                continue;
            }
            if (!(node instanceof Element element)) continue;
            String tag = element.normalName();
            if (tag.equals("br")) continue;
            if (tag.equals("img")) { foundImage = true; continue; }
            if (!List.of("a", "span").contains(tag)) return false;
            ImageOnlyResult nested = imageOnlyResult(element);
            if (!nested.onlyImages) return false;
            foundImage |= nested.foundImage;
        }
        return foundImage;
    }

    private static ImageOnlyResult imageOnlyResult(Element element) {
        boolean foundImage = false;
        for (org.jsoup.nodes.Node child : element.childNodes()) {
            if (child instanceof org.jsoup.nodes.TextNode text) {
                if (!text.text().isBlank()) return new ImageOnlyResult(false, foundImage);
            } else if (child instanceof Element nested) {
                if (nested.normalName().equals("br")) continue;
                if (nested.normalName().equals("img")) { foundImage = true; continue; }
                if (!List.of("a", "span").contains(nested.normalName())) return new ImageOnlyResult(false, foundImage);
                ImageOnlyResult result = imageOnlyResult(nested);
                if (!result.onlyImages) return result;
                foundImage |= result.foundImage;
            }
        }
        return new ImageOnlyResult(foundImage, foundImage);
    }

    private record ImageOnlyResult(boolean onlyImages, boolean foundImage) { }

    private static boolean isBlock(String tag) { return List.of("p", "blockquote", "pre", "table", "div", "section").contains(tag); }
    private static void addCode(VBox target, String value) { Label code = new Label(value); code.setWrapText(true); code.getStyleClass().add("mods-markdown-code-block"); target.getChildren().add(code); }
    private static void addParagraph(VBox target, String value) { if (!value.isBlank()) { TextFlow flow = new TextFlow(new Text(value)); flow.getStyleClass().add("mods-markdown-paragraph"); target.getChildren().add(flow); } }
    private static int parseInt(String value, int fallback) { try { int result = Integer.parseInt(value); return result > 0 && result <= 4096 ? result : fallback; } catch (Exception ignored) { return fallback; } }
    private static String resolve(String url, String base) { if (url == null || url.isBlank()) return ""; try { return URI.create(base).resolve(url.replace(" ", "%20")).toString(); } catch (Exception ignored) { return ""; } }
    private static String safeLink(String value) { try { URI uri = URI.create(value); String scheme = uri.getScheme(); return scheme == null || List.of("http", "https", "mailto").contains(scheme.toLowerCase(Locale.ROOT)) ? value : null; } catch (Exception ignored) { return null; } }
    private static String validBase(String value) { try { URI uri = URI.create(value == null || value.isBlank() ? "https://modrinth.com/" : value); return uri.isAbsolute() && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme())) ? uri.toString() : "https://modrinth.com/"; } catch (Exception ignored) { return "https://modrinth.com/"; } }
    private static boolean withinLimit(org.jsoup.nodes.Node node, int depth, Counter counter) {
        if (counter.limited) return false;
        if (++counter.nodes > MAX_DOM_NODES || depth > MAX_DEPTH) { counter.limited = true; return false; }
        return true;
    }
    private static final class Counter { int nodes; boolean limited; final Set<String> warnedCauses = new HashSet<>(); }
}
