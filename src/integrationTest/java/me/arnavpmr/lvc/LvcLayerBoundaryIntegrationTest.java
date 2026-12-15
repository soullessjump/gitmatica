package me.arnavpmr.lvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class LvcLayerBoundaryIntegrationTest
{
    static final Path SOURCE_ROOT = Path.of("src/main/java");
    static final Path CORE_SOURCE_ROOT = Path.of("core/src/main/java");
    static final Path LEGACY_PACKAGES = Path.of("src/integrationTest/layer-boundaries/legacy-packages.txt");
    static final Path ALLOWED_VIOLATIONS = Path.of("src/integrationTest/layer-boundaries/allowed-violations.txt");

    private static final String ROOT = "me.arnavpmr.lvc";
    private static final String CORE = ROOT + ".core";
    private static final String MC = ROOT + ".mc";
    private static final String LITEMATICA = ROOT + ".litematica";
    private static final List<String> CORE_LIBRARIES = List.of(
            "java.", "javax.", "org.eclipse.jgit.", "com.google.gson.", "org.apache.logging.log4j.");
    private static final List<String> LITEMATICA_LIBRARIES = List.of("fi.dy.masa.");

    private static final Pattern PACKAGE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final Pattern IMPORT = Pattern.compile("^\\s*import\\s+(?:static\\s+)?([\\w.]+)(?:\\.\\*)?\\s*;", Pattern.MULTILINE);
    private static final Pattern QUALIFIED = Pattern.compile(
            "(?<![\\w.])((?:java|javax|net|com|org|fi|it|me)(?:\\.[a-z_][\\w]*)+\\.[A-Z]\\w*)");
    private static final Pattern COMMENTS_AND_STRINGS = Pattern.compile(
            "//[^\\n]*|/\\*.*?\\*/|\"\"\"(?:\\\\.|[^\\\\])*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])+'",
            Pattern.DOTALL);

    private LvcLayerBoundaryIntegrationTest()
    {
    }

    enum Layer
    {
        CORE, MC, LITEMATICA, LEGACY
    }

    record Violation(String file, String reference)
    {
        String line()
        {
            return file + " -> " + reference;
        }
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("layer boundaries: layer rules classify references",
                LvcLayerBoundaryIntegrationTest::layerRulesClassifyReferences);
        IntegrationTestSupport.run("layer boundaries: scanner sees imports and qualified names",
                LvcLayerBoundaryIntegrationTest::scannerSeesImportsAndQualifiedNames);
        IntegrationTestSupport.run("layer boundaries: no new cross-layer references",
                LvcLayerBoundaryIntegrationTest::noNewCrossLayerReferences);
        IntegrationTestSupport.run("layer boundaries: no new code outside the layers",
                LvcLayerBoundaryIntegrationTest::noNewCodeOutsideTheLayers);
        IntegrationTestSupport.run("layer boundaries: core code lives only in the core subproject",
                LvcLayerBoundaryIntegrationTest::coreCodeLivesOnlyInTheCoreSubproject);
    }

    private static void layerRulesClassifyReferences()
    {
        IntegrationTestSupport.assertTrue(allowed(Layer.CORE, "java.util.List"), "core may use the JDK");
        IntegrationTestSupport.assertTrue(allowed(Layer.CORE, "org.eclipse.jgit.api.Git"), "core may use JGit");
        IntegrationTestSupport.assertTrue(allowed(Layer.CORE, CORE + ".model.LvcManifest"), "core may use core");
        IntegrationTestSupport.assertTrue(!allowed(Layer.CORE, "net.minecraft.world.phys.Vec3"), "core may not use MC");
        IntegrationTestSupport.assertTrue(!allowed(Layer.CORE, "fi.dy.masa.malilib.gui.GuiBase"), "core may not use MaLiLib");
        IntegrationTestSupport.assertTrue(!allowed(Layer.CORE, MC + ".world.Reader"), "core may not use mc");
        IntegrationTestSupport.assertTrue(!allowed(Layer.CORE, ROOT + ".model.LvcManifest"), "core may not use unplaced code");
        IntegrationTestSupport.assertTrue(allowed(Layer.MC, "net.minecraft.world.phys.Vec3"), "mc may use MC");
        IntegrationTestSupport.assertTrue(allowed(Layer.MC, CORE + ".model.LvcManifest"), "mc may use core");
        IntegrationTestSupport.assertTrue(!allowed(Layer.MC, "fi.dy.masa.litematica.Litematica"), "mc may not use Litematica");
        IntegrationTestSupport.assertTrue(!allowed(Layer.MC, LITEMATICA + ".gui.Screen"), "mc may not use litematica");
        IntegrationTestSupport.assertTrue(!allowed(Layer.MC, ROOT + ".gui.LvcGuiMain"), "mc may not use unplaced code");
        IntegrationTestSupport.assertTrue(allowed(Layer.LITEMATICA, "fi.dy.masa.litematica.Litematica"), "litematica may use Litematica");
        IntegrationTestSupport.assertTrue(allowed(Layer.LITEMATICA, MC + ".world.Reader"), "litematica may use mc");
        IntegrationTestSupport.assertTrue(allowed(Layer.LEGACY, "fi.dy.masa.litematica.Litematica"), "unplaced code is not checked");
        IntegrationTestSupport.assertEquals(Layer.CORE, layerOf(CORE), "core package");
        IntegrationTestSupport.assertEquals(Layer.MC, layerOf(MC + ".mixin"), "mc subpackage");
        IntegrationTestSupport.assertEquals(Layer.LEGACY, layerOf(ROOT + ".mcx"), "prefix must stop at a package boundary");
    }

    private static void scannerSeesImportsAndQualifiedNames()
    {
        String source = """
                package me.arnavpmr.lvc.core.sample;

                import java.util.List;
                import static net.minecraft.world.level.Level.OVERWORLD;
                import fi.dy.masa.malilib.gui.*;

                class Sample
                {
                    // net.minecraft.client.Minecraft in a comment
                    String text = "fi.dy.masa.litematica.Litematica in a string";
                    com.mojang.blaze3d.vertex.PoseStack stack;
                    List<String> names = this.names.List;
                }
                """;
        IntegrationTestSupport.assertEquals(
                new TreeSet<>(Set.of(
                        "java.util.List",
                        "net.minecraft.world.level.Level.OVERWORLD",
                        "fi.dy.masa.malilib.gui",
                        "com.mojang.blaze3d.vertex.PoseStack")),
                references(source),
                "scanned references");
        IntegrationTestSupport.assertEquals(CORE + ".sample", packageOf(source), "scanned package");
    }

    private static void noNewCrossLayerReferences() throws Exception
    {
        Set<String> actual = new TreeSet<>();
        for (Violation violation : scan())
        {
            actual.add(violation.line());
        }
        Set<String> allowed = readList(ALLOWED_VIOLATIONS);
        List<String> problems = new ArrayList<>();
        for (String line : actual)
        {
            if (!allowed.contains(line))
            {
                problems.add("new cross-layer reference: " + line);
            }
        }
        for (String line : allowed)
        {
            if (!actual.contains(line))
            {
                problems.add("fixed, remove it from " + ALLOWED_VIOLATIONS + ": " + line);
            }
        }
        failOn(problems, "See doc/agent/16-layers.md for what each layer may use.");
    }

    private static void noNewCodeOutsideTheLayers() throws Exception
    {
        Set<String> actual = new TreeSet<>();
        for (Path file : javaFiles(SOURCE_ROOT))
        {
            String pkg = packageOf(Files.readString(file, StandardCharsets.UTF_8));
            if (layerOf(pkg) == Layer.LEGACY)
            {
                actual.add(pkg);
            }
        }
        Set<String> allowed = readList(LEGACY_PACKAGES);
        List<String> problems = new ArrayList<>();
        for (String pkg : actual)
        {
            if (!allowed.contains(pkg))
            {
                problems.add("new package outside the layers, put it under "
                        + CORE + ", " + MC + " or " + LITEMATICA + ": " + pkg);
            }
        }
        for (String pkg : allowed)
        {
            if (!actual.contains(pkg))
            {
                problems.add("package is empty now, remove it from " + LEGACY_PACKAGES + ": " + pkg);
            }
        }
        failOn(problems, "See doc/agent/16-layers.md for where new code goes.");
    }

    // The core subproject has no Minecraft or Litematica on its classpath, so the compiler checks its references.
    private static void coreCodeLivesOnlyInTheCoreSubproject() throws Exception
    {
        List<String> problems = new ArrayList<>();
        for (Path file : javaFiles(SOURCE_ROOT))
        {
            String pkg = packageOf(Files.readString(file, StandardCharsets.UTF_8));
            if (layerOf(pkg) == Layer.CORE)
            {
                problems.add("core code outside the core subproject, move it to " + CORE_SOURCE_ROOT + ": " + file);
            }
        }
        List<Path> coreFiles = javaFiles(CORE_SOURCE_ROOT);
        IntegrationTestSupport.assertTrue(!coreFiles.isEmpty(), "core subproject sources found");
        for (Path file : coreFiles)
        {
            String pkg = packageOf(Files.readString(file, StandardCharsets.UTF_8));
            if (layerOf(pkg) != Layer.CORE)
            {
                problems.add("only " + CORE + " belongs in the core subproject: " + file);
            }
        }
        failOn(problems, "See doc/agent/16-layers.md for where new code goes.");
    }

    static List<Violation> scan() throws IOException
    {
        List<Violation> violations = new ArrayList<>();
        for (Path file : javaFiles(SOURCE_ROOT))
        {
            String source = Files.readString(file, StandardCharsets.UTF_8);
            Layer layer = layerOf(packageOf(source));
            String name = SOURCE_ROOT.relativize(file).toString().replace('\\', '/');
            for (String reference : references(source))
            {
                if (!allowed(layer, reference))
                {
                    violations.add(new Violation(name, reference));
                }
            }
        }
        return violations;
    }

    static Layer layerOf(String pkg)
    {
        if (inPackage(pkg, CORE))
        {
            return Layer.CORE;
        }
        if (inPackage(pkg, MC))
        {
            return Layer.MC;
        }
        if (inPackage(pkg, LITEMATICA))
        {
            return Layer.LITEMATICA;
        }
        return Layer.LEGACY;
    }

    static boolean allowed(Layer layer, String reference)
    {
        return switch (layer)
        {
            case CORE -> inPackage(reference, CORE) || CORE_LIBRARIES.stream().anyMatch(reference::startsWith);
            case MC -> inPackage(reference, CORE) || inPackage(reference, MC)
                    || (!inPackage(reference, ROOT) && LITEMATICA_LIBRARIES.stream().noneMatch(reference::startsWith));
            case LITEMATICA, LEGACY -> true;
        };
    }

    private static boolean inPackage(String name, String pkg)
    {
        return name.equals(pkg) || name.startsWith(pkg + ".");
    }

    static String packageOf(String source)
    {
        Matcher matcher = PACKAGE.matcher(source);
        return matcher.find() ? matcher.group(1) : "";
    }

    static Set<String> references(String source)
    {
        String code = COMMENTS_AND_STRINGS.matcher(source).replaceAll(" ");
        Set<String> references = new TreeSet<>();
        Matcher imports = IMPORT.matcher(code);
        while (imports.find())
        {
            references.add(imports.group(1));
        }
        String body = PACKAGE.matcher(IMPORT.matcher(code).replaceAll(" ")).replaceAll(" ");
        Matcher qualified = QUALIFIED.matcher(body);
        while (qualified.find())
        {
            references.add(qualified.group(1));
        }
        return references;
    }

    private static List<Path> javaFiles(Path root) throws IOException
    {
        try (Stream<Path> files = Files.walk(root))
        {
            return files.filter(file -> file.toString().endsWith(".java")).sorted().toList();
        }
    }

    private static Set<String> readList(Path file) throws IOException
    {
        Set<String> lines = new TreeSet<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8))
        {
            String trimmed = line.strip();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#"))
            {
                lines.add(trimmed);
            }
        }
        return lines;
    }

    private static void failOn(List<String> problems, String hint)
    {
        if (!problems.isEmpty())
        {
            throw new AssertionError(String.join("\n", problems) + "\n" + hint);
        }
    }
}
