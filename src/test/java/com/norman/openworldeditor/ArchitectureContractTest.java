package com.norman.openworldeditor;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Architectural fitness tests enforcing hard workspace invariants from {@code AGENTS.md}.
 */
class ArchitectureContractTest {

    private static final Path MAIN_JAVA = Path.of("src", "main", "java");

    @Test
    void noNativeOpenGlOrImguiInMainSources() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : javaFilesUnder(MAIN_JAVA)) {
            String content = Files.readString(file);
            if (content.contains("org.lwjgl.opengl.GL") || content.contains("import imgui.") || content.contains("imgui-java")) {
                violations.add(MAIN_JAVA.relativize(file).toString());
            }
        }
        assertTrue(violations.isEmpty(), "Native OpenGL / imgui forbidden: " + violations);
    }

    @Test
    void engineCoreRemainsPureJavaWithoutMinecraftOrNeoforgeImports() throws IOException {
        Path coreRoot = MAIN_JAVA.resolve(Path.of("com", "norman", "openworldeditor", "engine", "core"));
        List<String> violations = new ArrayList<>();
        for (Path file : javaFilesUnder(coreRoot)) {
            for (String line : Files.readAllLines(file)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("import net.minecraft.") || trimmed.startsWith("import net.neoforged.")) {
                    violations.add(coreRoot.relativize(file) + ": " + trimmed);
                }
            }
        }
        assertTrue(violations.isEmpty(), "engine/core must have zero MC/NeoForge imports: " + violations);
    }

    @Test
    void noLdlib2OrTaffyImportsAnywhere() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : javaFilesUnder(MAIN_JAVA)) {
            for (String line : Files.readAllLines(file)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("import com.lowdragmc.lowdraglib2.")
                        || trimmed.startsWith("import dev.vfyjxf.taffy.")) {
                    violations.add(MAIN_JAVA.relativize(file) + ": " + trimmed);
                }
            }
        }
        assertTrue(violations.isEmpty(), "LDLib2/Taffy imports must not exist anywhere: " + violations);
    }

    @Test
    void uiCoreAndWidgetRemainPureJava() throws IOException {
        Path[] pureRoots = {
                MAIN_JAVA.resolve(Path.of("com", "norman", "client", "ui", "core")),
                MAIN_JAVA.resolve(Path.of("com", "norman", "client", "ui", "widget"))
        };
        List<String> violations = new ArrayList<>();
        for (Path root : pureRoots) {
            for (Path file : javaFilesUnder(root)) {
                for (String line : Files.readAllLines(file)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("import net.minecraft.")
                            || trimmed.startsWith("import net.neoforged.")
                            || trimmed.startsWith("import org.lwjgl.")) {
                        violations.add(MAIN_JAVA.relativize(file) + ": " + trimmed);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "ui.core and ui.widget must remain pure Java: " + violations);
    }

    @Test
    void mc26SpecificUiApisAreIsolatedToMc26Adapter() throws IOException {
        Path editorRoot = MAIN_JAVA.resolve(Path.of("com", "norman", "client", "ui", "editor"));
        List<String> forbidden = List.of(
                "GuiGraphicsExtractor", "GuiElementRenderState", "RenderPipeline",
                "MouseButtonEvent", "KeyEvent", "CharacterEvent",
                "PreeditEvent", "IMEPreeditOverlay", "Matrix3x2fStack"
        );
        List<String> violations = new ArrayList<>();
        for (Path file : javaFilesUnder(editorRoot)) {
            String content = Files.readString(file);
            for (String token : forbidden) {
                if (content.contains(token)) {
                    violations.add(MAIN_JAVA.relativize(file) + ": " + token);
                }
            }
        }
        assertTrue(violations.isEmpty(), "MC 26.2 specific UI APIs must stay inside ui.mc26: " + violations);
    }

    @Test
    void neoForgeNetworkDoesNotImportClientClasses() throws IOException {
        Path networkFile = MAIN_JAVA.resolve(Path.of("com", "norman", "openworldeditor", "network", "NeoForgeNetwork.java"));
        List<String> violations = new ArrayList<>();
        for (String line : Files.readAllLines(networkFile)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("import com.norman.client.")) {
                violations.add(trimmed);
            }
        }
        assertTrue(violations.isEmpty(), "NeoForgeNetwork must not import client classes: " + violations);
    }

    @Test
    void noHashMapBlockPosBlockStateForVolumes() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : javaFilesUnder(MAIN_JAVA)) {
            for (String line : Files.readAllLines(file)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) {
                    continue;
                }
                if (trimmed.contains("HashMap<BlockPos, BlockState>")) {
                    violations.add(MAIN_JAVA.relativize(file) + ": " + trimmed);
                }
            }
        }
        assertTrue(violations.isEmpty(), "Use PalettedVolume instead of HashMap<BlockPos, BlockState>: " + violations);
    }

    private static List<Path> javaFilesUnder(Path root) throws IOException {
        if (!Files.exists(root)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".java")).toList();
        }
    }
}
