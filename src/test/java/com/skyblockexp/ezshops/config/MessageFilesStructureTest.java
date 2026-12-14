package com.skyblockexp.ezshops.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

/** Regression tests for #80: bundled message files must have no duplicate keys and a valid structure. */
class MessageFilesStructureTest {

    private static Map<String, Object> load(String lang) throws IOException {
        final LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try (InputStream in = MessageFilesStructureTest.class.getResourceAsStream("/messages/messages_" + lang + ".yml")) {
            assertNotNull(in, "missing messages_" + lang + ".yml");
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                final Map<String, Object> root = new Yaml(options).load(reader);
                return root;
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Object path(Map<String, Object> root, String dotted) {
        Object current = root;
        for (String part : dotted.split("\\.")) {
            if (!(current instanceof Map)) {
                return null;
            }
            current = ((Map<String, Object>) current).get(part);
        }
        return current;
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "nl", "zh"})
    void noDuplicateKeys(String lang) throws IOException {
        load(lang); // throws DuplicateKeyException on any duplicate key
    }

    @ParameterizedTest
    @ValueSource(strings = {"nl", "zh"})
    void shopCommonKeepsAllEntries(String lang) throws IOException {
        final Map<String, Object> root = load(lang);
        for (String key : new String[] {"buy-line", "sell-line", "shift-click-line", "cannot-sell-line",
                "buy-only-shift-line", "spawner-display-name", "item-display-name", "prices-may-change"}) {
            assertNotNull(path(root, "shop.common." + key), "shop.common." + key);
        }
        assertNotNull(path(root, "shop.common.menu.fill-display-name"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "nl", "zh"})
    void rotationsAreNotDoubleNested(String lang) throws IOException {
        final Map<String, Object> root = load(lang);
        assertNotNull(path(root, "shop.rotations.daily_specials.farming_frenzy.display-name"));
        assertFalse(path(root, "shop.shop") != null, "shop.shop must not exist");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "nl", "zh"})
    void stockGuiKeysUsedByStockGuiYmlResolve(String lang) throws IOException {
        final Map<String, Object> root = load(lang);
        assertInstanceOf(Map.class, path(root, "shop.stock.gui.see-all.lore"));
        for (String key : new String[] {"see-all.lore.line1", "see-all.lore.line2", "filters.all",
                "filters.blocks", "filters.items", "pagination.previous", "pagination.next",
                "localization.item-price-format", "localization.item-blocked",
                "localization.item-frozen", "localization.no-items"}) {
            assertNotNull(path(root, "shop.stock.gui." + key), "shop.stock.gui." + key);
        }
    }

    @SuppressWarnings("unchecked")
    private static void flatten(String prefix, Object node, Map<String, Object> out) {
        if (node instanceof Map) {
            for (Map.Entry<String, Object> e : ((Map<String, Object>) node).entrySet()) {
                flatten(prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey(), e.getValue(), out);
            }
        } else {
            out.put(prefix, node);
        }
    }

    private static boolean hasEnglishWords(Object value) {
        final String text = String.valueOf(value)
                .replaceAll("&.", "").replaceAll("\\{[^}]*}", "").replaceAll("\\[[^]]*]", "");
        return text.matches("(?s).*[A-Za-z]{2,}.*");
    }

    /** Regression tests for #81: messages_zh.yml must be fully translated. */
    @org.junit.jupiter.api.Test
    void chineseHasEveryEnglishKey() throws IOException {
        final Map<String, Object> en = new java.util.LinkedHashMap<>();
        final Map<String, Object> zh = new java.util.LinkedHashMap<>();
        flatten("", load("en"), en);
        flatten("", load("zh"), zh);
        for (String key : en.keySet()) {
            org.junit.jupiter.api.Assertions.assertTrue(zh.containsKey(key), "messages_zh.yml is missing " + key);
        }
    }

    @org.junit.jupiter.api.Test
    void chineseValuesAreTranslated() throws IOException {
        final Map<String, Object> en = new java.util.LinkedHashMap<>();
        final Map<String, Object> zh = new java.util.LinkedHashMap<>();
        flatten("", load("en"), en);
        flatten("", load("zh"), zh);
        for (Map.Entry<String, Object> entry : en.entrySet()) {
            final Object english = entry.getValue();
            if (hasEnglishWords(english)) {
                org.junit.jupiter.api.Assertions.assertNotEquals(english, zh.get(entry.getKey()),
                        "messages_zh.yml still has the English text for " + entry.getKey());
            }
        }
    }
}
