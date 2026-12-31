package com.gathin.tvhome;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** The TV inputs shown as tiles after the dock apps (config.xml, input_tiles): "input id=Name", in order. */
final class InputTiles {
    /** More than a TV has ports; a longer list is a mistake, and each entry costs a tile. */
    private static final int MAX = 12;
    private static final Pattern CONSOLE =
            Pattern.compile("\\b(ps ?\\d|playstation|xbox|switch|steam|console)", Pattern.CASE_INSENSITIVE);

    private InputTiles() {
    }

    /** Input id to tile name. An entry without both halves is skipped, and the first entry for an input wins. */
    static Map<String, String> parse(List<String> entries) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String entry : entries) {
            if (out.size() == MAX) break;
            int eq = entry.lastIndexOf('=');
            if (eq <= 0) continue;
            String id = entry.substring(0, eq).trim(), name = entry.substring(eq + 1).trim();
            if (!id.isEmpty() && !name.isEmpty() && !out.containsKey(id)) out.put(id, name);
        }
        return out;
    }

    static int icon(String name) {
        return CONSOLE.matcher(name).find() ? R.drawable.ic_gamepad : R.drawable.ic_input;
    }
}
