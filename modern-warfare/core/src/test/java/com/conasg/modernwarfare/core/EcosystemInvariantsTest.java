package com.conasg.modernwarfare.core;

import com.conasg.modernengineering.core.ui.PixelFont;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cross-ecosystem static invariant tests enforcing architectural rules, localization &amp; placeholder
 * parity, sound asset integrity, JSON syntax validity, tool/mineable tag coverage, and toolchain
 * alignment across all four modules ({@code :acoustics}, {@code :overpressure},
 * {@code :modern-engineering}, {@code :modern-warfare}).
 */
class EcosystemInvariantsTest {

    private record ModSpec(String dir, String modId) {}

    private static final List<ModSpec> MODS = List.of(
            new ModSpec("acoustics", "acoustics"),
            new ModSpec("overpressure", "overpressure"),
            new ModSpec("modern-engineering", "modern_engineering"),
            new ModSpec("modern-warfare", "modern_warfare")
    );

    private static final Set<String> OUR_MOD_IDS = Set.of(
            "acoustics", "overpressure", "modern_engineering", "modern_warfare");

    private static final Pattern IMPORT_PATTERN =
            Pattern.compile("^\\s*import\\s+(?:static\\s+)?(net\\.minecraft\\.|com\\.mojang\\.|net\\.fabricmc\\.)", Pattern.MULTILINE);

    private static final Pattern CLIENT_ONLY_REF_PATTERN =
            Pattern.compile("(?:^\\s*import\\s+(?:static\\s+)?|\\b)(net\\.minecraft\\.client\\.|com\\.mojang\\.blaze3d\\.|com\\.mojang\\.renderpearl\\.|net\\.fabricmc\\.fabric\\.api\\.client\\.|org\\.lwjgl\\.)", Pattern.MULTILINE);

    private static final Pattern TRANSLATABLE_CALL =
            Pattern.compile("Component\\.translatable\\s*\\(\\s*\"([^\"]+)\"");

    private static final Pattern FORMAT_PLACEHOLDER =
            Pattern.compile("%(?:\\d+\\$)?[-#+ 0,(]*(?:\\d+)?(?:\\.\\d+)?[a-zA-Z]");

    /** Too thin to stop a missile or the rain. */
    private static final Set<String> THIN_BLOCKS = Set.of(
            "runway_light", "barbed_wire", "small_flag", "large_flag", "team_banner", "team_wall_banner",
            "ash", "fallout_ash", "cable_insulator", "cable_rack", "conduit_gland", "emergency_light", "hv_bushing",
            "industrial_bulb", "light_switch", "panel_light", "short_antenna", "long_antenna", "security_camera",
            "field_camera");

    /** Without this tag the game's heightmap ignores a block, so missiles and rain fall straight through it. */
    @Test
    void everySolidBlockStopsWhatFallsOnIt() throws IOException {
        List<String> missing = new ArrayList<>();
        for (ModSpec mod : MODS) {
            Path resources = repoRoot().resolve(mod.dir()).resolve("fabric/src/main/resources");
            Path states = resources.resolve("assets/" + mod.modId() + "/blockstates");
            if (!Files.isDirectory(states)) continue;
            String tag = Files.readString(
                    resources.resolve("data/minecraft/tags/block/blocks_motion_no_leaves.json"), StandardCharsets.UTF_8);
            try (Stream<Path> files = Files.list(states)) {
                for (Path file : files.toList()) {
                    String name = file.getFileName().toString().replace(".json", "");
                    if (!THIN_BLOCKS.contains(name) && !tag.contains("\"" + mod.modId() + ":" + name + "\"")) {
                        missing.add(mod.modId() + ":" + name);
                    }
                }
            }
        }
        assertTrue(missing.isEmpty(), "Add to blocks_motion_no_leaves.json, or to THIN_BLOCKS: " + missing);
    }

    private static Path repoRoot() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.exists(p.resolve("settings.gradle.kts"))) {
            p = p.getParent();
        }
        assertNotNull(p, "Could not locate repository root (settings.gradle.kts)");
        return p;
    }

    @Test
    void coreModulesHaveZeroMinecraftMojangOrFabricImports() throws IOException {
        Path root = repoRoot();
        List<String> violations = new ArrayList<>();
        for (ModSpec mod : MODS) {
            Path coreSrc = root.resolve(mod.dir()).resolve("core/src/main/java");
            if (!Files.isDirectory(coreSrc)) continue;
            try (Stream<Path> walk = Files.walk(coreSrc)) {
                for (Path file : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                    String src = Files.readString(file, StandardCharsets.UTF_8);
                    Matcher m = IMPORT_PATTERN.matcher(src);
                    if (m.find()) {
                        violations.add(root.relativize(file) + " imports forbidden " + m.group(1) + "*");
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "Cardinal Architecture Rule violated — :core modules must have zero Minecraft/Fabric imports:\n"
                        + String.join("\n", violations));
    }

    /** It says yes to land that is still being made, and the next look at a block there stops the server for seconds. */
    @Test
    void explosionsNeverTrustHasChunk() throws IOException {
        Path root = repoRoot();
        List<String> found = new ArrayList<>();
        Pattern trusting = Pattern.compile("\\.hasChunk(At)?\\(");
        try (Stream<Path> walk = Files.walk(root.resolve("overpressure/fabric/src/main/java"))) {
            for (Path file : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                String name = file.toString();
                if (!name.contains("gametest") && !name.endsWith("LoadedLand.java")
                        && trusting.matcher(stripComments(Files.readString(file, StandardCharsets.UTF_8))).find()) {
                    found.add(root.relativize(file).toString());
                }
            }
        }
        assertTrue(found.isEmpty(), "Ask LoadedLand instead: " + found);
    }

    @Test
    void fabricMainSourcesHaveZeroClientOnlyImports() throws IOException {
        Path root = repoRoot();
        List<String> violations = new ArrayList<>();
        for (ModSpec mod : MODS) {
            Path mainSrc = root.resolve(mod.dir()).resolve("fabric/src/main/java");
            if (!Files.isDirectory(mainSrc)) continue;
            try (Stream<Path> walk = Files.walk(mainSrc)) {
                for (Path file : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                    String src = stripComments(Files.readString(file, StandardCharsets.UTF_8));
                    Matcher m = CLIENT_ONLY_REF_PATTERN.matcher(src);
                    if (m.find()) {
                        violations.add(root.relativize(file) + " references client-only package " + m.group(1) + "*");
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "Dedicated-server safety violated — fabric/src/main/java must not reference client-only packages:\n"
                        + String.join("\n", violations));
    }

    @Test
    void allShadersHaveValidVersionDirectivesAndBalancedBraces() throws IOException {
        Path root = repoRoot();
        List<String> failures = new ArrayList<>();
        int checked = 0;
        for (ModSpec mod : MODS) {
            Path shaderDir = root.resolve(mod.dir()).resolve("fabric/src/client/resources/assets/" + mod.modId() + "/shaders");
            if (!Files.isDirectory(shaderDir)) continue;
            try (Stream<Path> walk = Files.walk(shaderDir)) {
                for (Path file : walk.filter(f -> {
                    String s = f.toString();
                    return s.endsWith(".fsh") || s.endsWith(".vsh");
                }).toList()) {
                    checked++;
                    String raw = Files.readString(file, StandardCharsets.UTF_8);
                    String stripped = stripComments(raw);
                    if (!raw.trim().startsWith("#version ")) {
                        failures.add(root.relativize(file) + " does not start with a #version directive");
                    }
                    if (!stripped.contains("void main(")) {
                        failures.add(root.relativize(file) + " does not declare void main()");
                    }
                    int braces = 0;
                    int parens = 0;
                    for (int i = 0; i < stripped.length(); i++) {
                        char ch = stripped.charAt(i);
                        if (ch == '{') braces++;
                        else if (ch == '}') braces--;
                        else if (ch == '(') parens++;
                        else if (ch == ')') parens--;
                        if (braces < 0 || parens < 0) {
                            failures.add(root.relativize(file) + " has mismatched closing delimiter");
                            break;
                        }
                    }
                    if (braces != 0 || parens != 0) {
                        failures.add(root.relativize(file) + " has unbalanced delimiters (braces=" + braces + ", parens=" + parens + ")");
                    }
                }
            }
        }
        assertTrue(checked >= 2, "Expected >= 2 GLSL shaders across ecosystem, found " + checked);
        assertTrue(failures.isEmpty(), "Shader static check failures:\n" + String.join("\n", failures));
    }

    @Test
    void allResourceJsonFilesAreValidAndLangFilesHaveNoDuplicateKeys() throws IOException {
        Path root = repoRoot();
        List<String> failures = new ArrayList<>();
        int checked = 0;

        for (ModSpec mod : MODS) {
            for (String srcSet : List.of("fabric/src/main/resources", "fabric/src/client/resources")) {
                Path resDir = root.resolve(mod.dir()).resolve(srcSet);
                if (!Files.isDirectory(resDir)) continue;
                try (Stream<Path> walk = Files.walk(resDir)) {
                    for (Path file : walk.filter(f -> f.toString().endsWith(".json")).toList()) {
                        checked++;
                        String text = Files.readString(file, StandardCharsets.UTF_8);
                        boolean rejectDuplicates = file.getFileName().toString().equals("en_us.json");
                        try {
                            new StrictJsonParser(text, rejectDuplicates).parseRoot();
                        } catch (IllegalArgumentException e) {
                            failures.add(root.relativize(file) + ": " + e.getMessage());
                        }
                    }
                }
            }
        }
        assertTrue(checked > 50, "Expected >50 resource JSON files across ecosystem, found " + checked);
        assertTrue(failures.isEmpty(), "Invalid JSON resources:\n" + String.join("\n", failures));
    }

    /** The game ignores these older keys without a word, and the block then drops too much. */
    private static final Set<String> OLD_LOOT_KEYS = Set.of("conditions", "functions", "function");

    @Test
    void lootTablesUseTheKeysTheGameReads() throws IOException {
        Path root = repoRoot();
        List<String> failures = new ArrayList<>();
        int checked = 0;
        for (ModSpec mod : MODS) {
            Path tables = root.resolve(mod.dir()).resolve("fabric/src/main/resources/data/" + mod.modId() + "/loot_table");
            if (!Files.isDirectory(tables)) continue;
            try (Stream<Path> walk = Files.walk(tables)) {
                for (Path file : walk.filter(f -> f.toString().endsWith(".json")).toList()) {
                    checked++;
                    Set<String> old = new HashSet<>();
                    findOldLootKeys(new StrictJsonParser(Files.readString(file, StandardCharsets.UTF_8), true).parseRoot(), old);
                    if (!old.isEmpty()) {
                        failures.add(root.relativize(file) + ": " + old);
                    }
                }
            }
        }
        assertTrue(checked > 50, "Expected >50 loot tables across ecosystem, found " + checked);
        assertTrue(failures.isEmpty(), "Loot tables with old keys; use \"condition\" and \"modifier\", each with a \"type\":\n"
                + String.join("\n", failures));
    }

    private static void findOldLootKeys(Object json, Set<String> found) {
        if (json instanceof Map<?, ?> object) {
            object.forEach((key, value) -> {
                if (key instanceof String name && OLD_LOOT_KEYS.contains(name)) {
                    found.add(name);
                }
                findOldLootKeys(value, found);
            });
        } else if (json instanceof List<?> list) {
            list.forEach(value -> findOldLootKeys(value, found));
        }
    }

    @Test
    void allTranslatableKeysExistAndMatchPlaceholderCounts() throws IOException {
        Path root = repoRoot();
        Map<String, Map<String, String>> langByMod = loadAllLangMaps(root);
        Map<String, String> allLang = new HashMap<>();
        langByMod.values().forEach(allLang::putAll);

        List<String> failures = new ArrayList<>();
        for (ModSpec mod : MODS) {
            for (String srcSet : List.of("fabric/src/main/java", "fabric/src/client/java")) {
                Path srcDir = root.resolve(mod.dir()).resolve(srcSet);
                if (!Files.isDirectory(srcDir)) continue;
                try (Stream<Path> walk = Files.walk(srcDir)) {
                    for (Path file : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                        String src = stripComments(Files.readString(file, StandardCharsets.UTF_8));
                        Matcher m = TRANSLATABLE_CALL.matcher(src);
                        while (m.find()) {
                            String key = m.group(1);
                            String keyOwner = extractOwnedNamespace(key);
                            if (keyOwner == null) continue;

                            int nextIdx = skipWhitespace(src, m.end());
                            if (nextIdx < src.length() && src.charAt(nextIdx) == '+') {
                                boolean anyMatch = allLang.keySet().stream().anyMatch(k -> k.startsWith(key));
                                if (!anyMatch) {
                                    failures.add(root.relativize(file) + ": no translation keys match dynamic prefix \"" + key + "\"");
                                }
                                continue;
                            }

                            String template = allLang.get(key);
                            if (template == null) {
                                failures.add(root.relativize(file) + ": missing translation key \"" + key + "\"");
                                continue;
                            }
                            int expectedArgs = countFormatPlaceholders(template);
                            int actualArgs = countExtraCallArgs(src, m.end());
                            if (actualArgs >= 0 && actualArgs != expectedArgs) {
                                failures.add(root.relativize(file) + ": key \"" + key + "\" expects "
                                        + expectedArgs + " arg(s) (\"" + template + "\") but call passes " + actualArgs);
                            }
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), "Translation / placeholder mismatches:\n" + String.join("\n", failures));
    }

    @Test
    void allSoundsJsonSubtitlesAndOggAssetsExist() throws IOException {
        Path root = repoRoot();
        Map<String, Map<String, String>> langByMod = loadAllLangMaps(root);
        List<String> failures = new ArrayList<>();

        for (ModSpec mod : MODS) {
            Path assetsDir = root.resolve(mod.dir()).resolve("fabric/src/main/resources/assets").resolve(mod.modId());
            Path soundsJson = assetsDir.resolve("sounds.json");
            if (!Files.exists(soundsJson)) continue;

            Map<String, Object> parsed = asObject(new StrictJsonParser(
                    Files.readString(soundsJson, StandardCharsets.UTF_8), true).parseRoot());
            Map<String, String> modLang = langByMod.getOrDefault(mod.modId(), Map.of());

            for (Map.Entry<String, Object> entry : parsed.entrySet()) {
                Map<String, Object> def = asObject(entry.getValue());
                Object sub = def.get("subtitle");
                if (sub instanceof String subKey && !modLang.containsKey(subKey)) {
                    failures.add(mod.modId() + "/sounds.json [" + entry.getKey() + "]: missing subtitle key \"" + subKey + "\"");
                }
                Object soundsObj = def.get("sounds");
                if (soundsObj instanceof List<?> list) {
                    for (Object item : list) {
                        String soundRef = (item instanceof String s)
                                ? s
                                : (item instanceof Map<?, ?> map && map.get("name") instanceof String s ? s : null);
                        if (soundRef == null) continue;
                        String ns = mod.modId();
                        String rel = soundRef;
                        int colon = soundRef.indexOf(':');
                        if (colon >= 0) {
                            ns = soundRef.substring(0, colon);
                            rel = soundRef.substring(colon + 1);
                        }
                        if (ns.equals(mod.modId())) {
                            Path ogg = assetsDir.resolve("sounds").resolve(rel + ".ogg");
                            if (!Files.exists(ogg)) {
                                failures.add(mod.modId() + "/sounds.json [" + entry.getKey() + "]: missing audio file " + root.relativize(ogg));
                            }
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), "Sound asset integrity errors:\n" + String.join("\n", failures));
    }

    @Test
    void allRequiresCorrectToolBlocksAppearInMineableTags() throws IOException {
        Path root = repoRoot();
        Set<String> mineable = new HashSet<>();
        for (ModSpec mod : MODS) {
            Path mineableDir = root.resolve(mod.dir())
                    .resolve("fabric/src/main/resources/data/minecraft/tags/block/mineable");
            if (!Files.isDirectory(mineableDir)) continue;
            try (Stream<Path> walk = Files.walk(mineableDir)) {
                for (Path tagFile : walk.filter(f -> f.toString().endsWith(".json")).toList()) {
                    Map<String, Object> obj = asObject(new StrictJsonParser(
                            Files.readString(tagFile, StandardCharsets.UTF_8), false).parseRoot());
                    if (obj.get("values") instanceof List<?> values) {
                        for (Object v : values) {
                            if (v instanceof String s) mineable.add(s);
                        }
                    }
                }
            }
        }

        // Verify key Survival-harvestable blocks requiring tools are tagged
        List<String> mustBeMineable = List.of(
                "modern_warfare:radar",
                "modern_warfare:radar_medium",
                "modern_warfare:radar_array",
                "modern_warfare:assembly_bench",
                "modern_warfare:launcher",
                "modern_warfare:ballistic_launcher",
                "modern_warfare:panel",
                "modern_warfare:strike_monitor",
                "modern_warfare:uav_monitor",
                "modern_warfare:cctv_monitor",
                "modern_warfare:security_camera",
                "modern_warfare:field_camera",
                "modern_warfare:battery",
                "modern_warfare:abm_battery",
                "modern_warfare:laser_turret",
                "modern_warfare:ciws",
                "modern_warfare:jammer",
                "modern_warfare:siren",
                "modern_warfare:console",
                "modern_warfare:base_station",
                "modern_warfare:field_relay",
                "modern_engineering:cable_insulator",
                "modern_engineering:crusher",
                "modern_engineering:mixer",
                "modern_engineering:induction_smelter",
                "modern_engineering:gas_centrifuge",
                "modern_engineering:satellite_dish"
        );
        List<String> missing = mustBeMineable.stream().filter(id -> !mineable.contains(id)).toList();
        assertTrue(missing.isEmpty(), "Blocks missing from minecraft:mineable/* tags: " + missing);
    }

    @Test
    void modMetadataAndCoreToolchainsMatchGradleProperties() throws IOException {
        Path root = repoRoot();
        Properties props = new Properties();
        try (var in = Files.newInputStream(root.resolve("gradle.properties"))) {
            props.load(in);
        }
        String mcVer = props.getProperty("minecraft_version");
        String loaderVer = props.getProperty("fabric_loader_version");
        String fapiVer = props.getProperty("fabric_api_version");
        String fapiBase = fapiVer.contains("+") ? fapiVer.substring(0, fapiVer.indexOf('+')) : fapiVer;

        List<String> failures = new ArrayList<>();
        for (ModSpec mod : MODS) {
            Path fmjPath = root.resolve(mod.dir()).resolve("fabric/src/main/resources/fabric.mod.json");
            Map<String, Object> fmj = asObject(new StrictJsonParser(
                    Files.readString(fmjPath, StandardCharsets.UTF_8), true).parseRoot());
            assertEquals(mod.modId(), fmj.get("id"), "fabric.mod.json id mismatch for " + mod.dir());

            Map<String, Object> deps = asObject(fmj.get("depends"));
            if (!mcVer.equals(deps.get("minecraft"))) {
                failures.add(mod.dir() + " fabric.mod.json minecraft=" + deps.get("minecraft") + " != " + mcVer);
            }
            if (!(">=" + loaderVer).equals(deps.get("fabricloader"))) {
                failures.add(mod.dir() + " fabric.mod.json fabricloader=" + deps.get("fabricloader") + " != >=" + loaderVer);
            }
            if (!(">=" + fapiBase).equals(deps.get("fabric-api"))) {
                failures.add(mod.dir() + " fabric.mod.json fabric-api=" + deps.get("fabric-api") + " != >=" + fapiBase);
            }
            if (!">=25".equals(deps.get("java"))) {
                failures.add(mod.dir() + " fabric.mod.json java=" + deps.get("java") + " != >=25");
            }

            Path coreGradle = root.resolve(mod.dir()).resolve("core/build.gradle.kts");
            String coreText = Files.readString(coreGradle, StandardCharsets.UTF_8);
            if (!coreText.contains("JavaLanguageVersion.of(25)")) {
                failures.add(root.relativize(coreGradle) + " does not target Java 25");
            }

            Path fabricGradle = root.resolve(mod.dir()).resolve("fabric/build.gradle.kts");
            String fabricText = Files.readString(fabricGradle, StandardCharsets.UTF_8);
            for (String legacy : List.of("ordnance", "flexcables", "Hyperborea")) {
                if (fabricText.toLowerCase(java.util.Locale.ROOT).contains(legacy.toLowerCase(java.util.Locale.ROOT))) {
                    failures.add(root.relativize(fabricGradle) + " contains legacy reference \"" + legacy + "\"");
                }
            }
        }
        assertTrue(failures.isEmpty(), "Metadata / build alignment errors:\n" + String.join("\n", failures));
    }

    @Test
    void pixelFontSupportsIntentionalInterpunctGlyph() {
        byte[] dot = PixelFont.glyph('\u00B7');
        byte[] question = PixelFont.glyph('?');
        assertNotSame(question, dot, "PixelFont must render U+00B7 interpunct rather than falling back to '?'");
    }

    // ---- Helpers ----

    private static Map<String, Map<String, String>> loadAllLangMaps(Path root) throws IOException {
        Map<String, Map<String, String>> out = new HashMap<>();
        for (ModSpec mod : MODS) {
            Path langFile = root.resolve(mod.dir())
                    .resolve("fabric/src/main/resources/assets")
                    .resolve(mod.modId())
                    .resolve("lang/en_us.json");
            if (!Files.exists(langFile)) continue;
            Map<String, Object> raw = asObject(new StrictJsonParser(
                    Files.readString(langFile, StandardCharsets.UTF_8), true).parseRoot());
            Map<String, String> flat = new HashMap<>();
            raw.forEach((k, v) -> {
                if (v instanceof String s) flat.put(k, s);
            });
            out.put(mod.modId(), flat);
        }
        return out;
    }

    private static String extractOwnedNamespace(String key) {
        String[] parts = key.split("\\.");
        if (parts.length >= 2 && OUR_MOD_IDS.contains(parts[1])) {
            return parts[1];
        }
        if (parts.length >= 3 && "key".equals(parts[0]) && "category".equals(parts[1]) && OUR_MOD_IDS.contains(parts[2])) {
            return parts[2];
        }
        return null;
    }

    private static int countFormatPlaceholders(String template) {
        String cleaned = template.replace("%%", "");
        Matcher m = FORMAT_PLACEHOLDER.matcher(cleaned);
        int count = 0;
        while (m.find()) count++;
        return count;
    }

    /**
     * Counts extra comma-separated arguments after the first string literal inside
     * {@code Component.translatable("key", arg1, arg2)}. Returns {@code -1} if call shape is complex.
     */
    private static int skipWhitespace(String src, int idx) {
        int i = idx;
        while (i < src.length() && Character.isWhitespace(src.charAt(i))) i++;
        return i;
    }

    private static int countExtraCallArgs(String src, int posAfterFirstString) {
        int i = posAfterFirstString;
        int n = src.length();
        while (i < n && Character.isWhitespace(src.charAt(i))) i++;
        if (i >= n) return -1;
        if (src.charAt(i) == ')') return 0;
        if (src.charAt(i) != ',') return -1;

        int args = 1;
        int depth = 0;
        boolean inStr = false;
        boolean inChr = false;
        i++; // skip first comma
        for (; i < n; i++) {
            char c = src.charAt(i);
            if (inStr) {
                if (c == '\\') { i++; continue; }
                if (c == '"') inStr = false;
                continue;
            }
            if (inChr) {
                if (c == '\\') { i++; continue; }
                if (c == '\'') inChr = false;
                continue;
            }
            if (c == '"') { inStr = true; continue; }
            if (c == '\'') { inChr = true; continue; }
            if (c == '(' || c == '[' || c == '{') depth++;
            else if (c == ')' || c == ']' || c == '}') {
                if (depth == 0) {
                    return c == ')' ? args : -1;
                }
                depth--;
            } else if (c == ',' && depth == 0) {
                args++;
            }
        }
        return -1;
    }

    private static String stripComments(String src) {
        StringBuilder out = new StringBuilder(src.length());
        int n = src.length();
        boolean inStr = false;
        for (int i = 0; i < n; i++) {
            char c = src.charAt(i);
            if (inStr) {
                out.append(c);
                if (c == '\\' && i + 1 < n) {
                    out.append(src.charAt(++i));
                } else if (c == '"') {
                    inStr = false;
                }
                continue;
            }
            if (c == '"') {
                inStr = true;
                out.append(c);
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                while (i < n && src.charAt(i) != '\n') i++;
                if (i < n) out.append('\n');
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < n && !(src.charAt(i) == '*' && src.charAt(i + 1) == '/')) i++;
                i++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asObject(Object o) {
        if (!(o instanceof Map<?, ?> m)) {
            throw new IllegalArgumentException("Expected JSON object, got " + (o == null ? "null" : o.getClass().getSimpleName()));
        }
        return (Map<String, Object>) m;
    }

    /** Zero-dependency strict RFC 8259 JSON parser (rejects trailing commas and optionally duplicate keys). */
    private static final class StrictJsonParser {
        private final String s;
        private final boolean rejectDuplicateKeys;
        private int pos;

        StrictJsonParser(String s, boolean rejectDuplicateKeys) {
            this.s = s;
            this.rejectDuplicateKeys = rejectDuplicateKeys;
        }

        Object parseRoot() {
            skipWs();
            Object v = parseValue();
            skipWs();
            if (pos != s.length()) {
                throw new IllegalArgumentException("Trailing characters at offset " + pos);
            }
            return v;
        }

        private Object parseValue() {
            skipWs();
            if (pos >= s.length()) throw new IllegalArgumentException("Unexpected EOF");
            return switch (s.charAt(pos)) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> parseLiteral("true", true);
                case 'f' -> parseLiteral("false", false);
                case 'n' -> parseLiteral("null", null);
                default -> parseNumber();
            };
        }

        private Map<String, Object> parseObject() {
            pos++; // '{'
            skipWs();
            Map<String, Object> map = new LinkedHashMap<>();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWs();
                if (pos >= s.length() || s.charAt(pos) != '"') {
                    throw new IllegalArgumentException("Expected string key at offset " + pos);
                }
                String key = parseString();
                if (rejectDuplicateKeys && map.containsKey(key)) {
                    throw new IllegalArgumentException("Duplicate key \"" + key + "\"");
                }
                skipWs();
                if (pos >= s.length() || s.charAt(pos) != ':') {
                    throw new IllegalArgumentException("Expected ':' at offset " + pos);
                }
                pos++;
                map.put(key, parseValue());
                skipWs();
                if (pos >= s.length()) throw new IllegalArgumentException("Unterminated object");
                char c = s.charAt(pos++);
                if (c == '}') return map;
                if (c != ',') throw new IllegalArgumentException("Expected ',' or '}' at offset " + (pos - 1));
            }
        }

        private List<Object> parseArray() {
            pos++; // '['
            skipWs();
            List<Object> list = new ArrayList<>();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWs();
                if (pos >= s.length()) throw new IllegalArgumentException("Unterminated array");
                char c = s.charAt(pos++);
                if (c == ']') return list;
                if (c != ',') throw new IllegalArgumentException("Expected ',' or ']' at offset " + (pos - 1));
            }
        }

        private String parseString() {
            pos++; // '"'
            StringBuilder sb = new StringBuilder();
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c < 0x20) throw new IllegalArgumentException("Unescaped control char in string at offset " + (pos - 1));
                if (c == '\\') {
                    if (pos >= s.length()) throw new IllegalArgumentException("Unterminated escape");
                    char esc = s.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > s.length()) throw new IllegalArgumentException("Bad \\u escape");
                            sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("Invalid escape \\" + esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated string");
        }

        private Object parseLiteral(String expected, Object value) {
            if (!s.startsWith(expected, pos)) {
                throw new IllegalArgumentException("Unexpected token at offset " + pos);
            }
            pos += expected.length();
            return value;
        }

        private Double parseNumber() {
            int start = pos;
            if (s.charAt(pos) == '-') pos++;
            if (pos >= s.length() || !Character.isDigit(s.charAt(pos))) {
                throw new IllegalArgumentException("Invalid number at offset " + start);
            }
            if (s.charAt(pos) == '0') pos++;
            else while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
            if (pos < s.length() && s.charAt(pos) == '.') {
                pos++;
                if (pos >= s.length() || !Character.isDigit(s.charAt(pos))) {
                    throw new IllegalArgumentException("Invalid fractional number at offset " + start);
                }
                while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
            }
            if (pos < s.length() && (s.charAt(pos) == 'e' || s.charAt(pos) == 'E')) {
                pos++;
                if (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) pos++;
                if (pos >= s.length() || !Character.isDigit(s.charAt(pos))) {
                    throw new IllegalArgumentException("Invalid exponent at offset " + start);
                }
                while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
            }
            return Double.parseDouble(s.substring(start, pos));
        }

        private void skipWs() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++;
                else break;
            }
        }
    }
}
