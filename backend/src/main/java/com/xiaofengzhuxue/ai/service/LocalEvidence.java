package com.xiaofengzhuxue.ai.service;

import com.xiaofengzhuxue.policy.dto.PolicyDto.Chunk;
import java.util.ArrayList;
import java.util.List;

/** Local models select complete sentences. Their generated prose is never used as policy text. */
final class LocalEvidence {
    record Sentence(Chunk source, String text) {}
    private final List<Sentence> sentences = new ArrayList<>();

    String render(List<Chunk> references) {
        var input = new StringBuilder();
        for (var ref : references) {
            input.append("\n").append(ref.title()).append(" ").append(ref.articleNo());
            String excerpt = ref.excerpt().replaceAll("\\[[^\\]]+\\]\\(\\.\\./[^)]+\\)", "").strip();
            for (String part : excerpt.split("(?<=[。！？])|\\R")) {
                String text = part.strip();
                if (text.isEmpty() || text.matches("[·\\s]+")) continue;
                if (text.matches("#{1,6}\\s+.+")) {
                    input.append(" ").append(text.replaceFirst("^#+\\s+", ""));
                    continue;
                }
                sentences.add(new Sentence(ref, text));
                input.append("\nS").append(sentences.size()).append(" ").append(text);
            }
        }
        return input.toString();
    }

    static boolean containsControlLine(String body) {
        return body.lines().map(String::strip).anyMatch(line ->
                line.matches("GENERAL|NONE|DENY|(?:S|REF)[0-9]+.*"));
    }

    List<Sentence> select(String line) {
        if (!line.matches("S[1-9][0-9]{0,5}(?:[,， ]+S[1-9][0-9]{0,5}){0,4}")) return List.of();
        var result = new ArrayList<Sentence>();
        for (String id : line.split("[,， ]+")) {
            int index = Integer.parseInt(id.substring(1)) - 1;
            if (index >= sentences.size()) return List.of();
            var sentence = sentences.get(index);
            if (!result.contains(sentence)) result.add(sentence);
        }
        return result;
    }
}
