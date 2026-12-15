package com.oneai.graph;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 规则抽取器：从中文/英文文本中抽取实体与关系。
 *
 * <p>设计取舍：先用确定性规则保证可解释与可测试，模型抽取作为后续增强；
 * 关系词映射为稳定语义（IS_A / CONTAINS / USES ...），便于检索与可视化。
 */
@Component
public class GraphExtractor {

    public record Entity(String name, String type) {
    }

    public record Relation(String source, String target, String type) {
    }

    public record Extraction(List<Entity> entities, List<Relation> relations) {
    }

    private static final Map<String, String> MARKERS = new LinkedHashMap<>();
    private static final Set<String> STOPWORDS = Set.of(
            "这个", "那个", "我们", "他们", "它们", "你们", "一个", "一种", "这些", "那些",
            "可以", "可能", "需要", "应该", "已经", "没有", "不是", "就是", "以及", "同时",
            "the", "this", "that", "with", "from", "into", "your", "their");

    private static final Pattern QUOTED = Pattern.compile("[「《“\"']([^」》”\"']{2,20})[」》”\"']");
    private static final Pattern ENGLISH = Pattern.compile("\\b[A-Z][A-Za-z0-9_]{2,24}\\b");
    private static final int MAX_NAME_LENGTH = 24;

    static {
        MARKERS.put("属于", "BELONGS_TO");
        MARKERS.put("包含", "CONTAINS");
        MARKERS.put("依赖", "DEPENDS_ON");
        MARKERS.put("基于", "BASED_ON");
        MARKERS.put("关联", "RELATED_TO");
        MARKERS.put("包括", "CONTAINS");
        MARKERS.put("支持", "SUPPORTS");
        MARKERS.put("使用", "USES");
        MARKERS.put("需要", "REQUIRES");
        MARKERS.put("导致", "CAUSES");
        MARKERS.put("是", "IS_A");
    }

    public Extraction extract(String text) {
        Map<String, Entity> entities = new LinkedHashMap<>();
        List<Relation> relations = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return new Extraction(List.of(), List.of());
        }

        Matcher quoted = QUOTED.matcher(text);
        while (quoted.find()) {
            addEntity(entities, quoted.group(1), "TERM");
        }
        Matcher english = ENGLISH.matcher(text);
        while (english.find()) {
            addEntity(entities, english.group(), "TERM");
        }

        for (String sentence : text.split("[。！？!?；;\\n]")) {
            if (sentence.isBlank()) {
                continue;
            }
            for (Map.Entry<String, String> marker : MARKERS.entrySet()) {
                int index = sentence.indexOf(marker.getKey());
                if (index <= 0) {
                    continue;
                }
                String left = clean(lastClause(sentence.substring(0, index)));
                String right = clean(firstClause(sentence.substring(index + marker.getKey().length())));
                if (!valid(left) || !valid(right) || left.equals(right)) {
                    continue;
                }
                addEntity(entities, left, "CONCEPT");
                addEntity(entities, right, "CONCEPT");
                if (relations.stream().noneMatch(relation -> relation.source().equals(left)
                        && relation.target().equals(right) && relation.type().equals(marker.getValue()))) {
                    relations.add(new Relation(left, right, marker.getValue()));
                }
                break;
            }
        }
        return new Extraction(new ArrayList<>(entities.values()), relations);
    }

    private void addEntity(Map<String, Entity> entities, String raw, String type) {
        String name = clean(raw);
        if (!valid(name) || entities.containsKey(name)) {
            return;
        }
        entities.put(name, new Entity(name, type));
    }

    private static boolean valid(String name) {
        if (name == null || name.length() < 2 || name.length() > MAX_NAME_LENGTH) {
            return false;
        }
        if (STOPWORDS.contains(name.toLowerCase())) {
            return false;
        }
        return name.codePoints().anyMatch(ch -> Character.isLetterOrDigit(ch));
    }

    private static String lastClause(String value) {
        int index = Math.max(Math.max(value.lastIndexOf('，'), value.lastIndexOf(',')),
                Math.max(value.lastIndexOf('：'), value.lastIndexOf(':')));
        return value.substring(index + 1);
    }

    private static String firstClause(String value) {
        int index = -1;
        for (char separator : new char[]{'，', ',', '、', '：', ':', '。', '.', '；', ';'}) {
            int found = value.indexOf(separator);
            if (found >= 0 && (index < 0 || found < index)) {
                index = found;
            }
        }
        return index >= 0 ? value.substring(0, index) : value;
    }

    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        String result = value.strip();
        result = result.replaceAll("^[\\-*•\\d.、)）\\s]+", "");
        result = result.replaceAll("^[「《“\"'（(\\[]+", "");
        result = result.replaceAll("[」》”\"'）)\\]]+$", "");
        result = result.replaceAll("[，,。.、；;：:！？!?\\s]+$", "");
        return result.strip();
    }
}
