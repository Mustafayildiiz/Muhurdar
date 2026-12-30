package com.muhurdar.agent;

import com.muhurdar.agent.RuleTest.Level;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Finds the tests of the application that name a rule, such as {@code @Tag("R1")}, in their
 * sources. The sources are only parsed: the agent must not depend on the application.
 */
final class TestSources {

  private static final Set<String> TEST_ANNOTATIONS =
      Set.of("Test", "ParameterizedTest", "RepeatedTest");
  private static final Pattern RULE = Pattern.compile("\"(R(?:[1-9]|1[01]))\"");

  /** A test that expects one of these, or an exception, expects a refusal. */
  private final Pattern refusal;

  private final List<RuleTest> tests = new ArrayList<>();
  private int untagged;

  /**
   * @param errorCodes the catalog in docs/12-error-codes.md
   * @param folders are searched with everything below them; missing ones are left out
   */
  TestSources(Collection<String> errorCodes, List<Path> folders) {
    refusal = Pattern.compile("\\b(assertThrows|" + String.join("|", errorCodes) + ")\\b");
    List<Path> files = new ArrayList<>();
    for (Path folder : folders) {
      if (Files.isDirectory(folder)) {
        try (Stream<Path> found = Files.walk(folder)) {
          found.filter(file -> levelOf(file) != null).sorted().forEach(files::add);
        } catch (IOException e) {
          throw new UncheckedIOException(e);
        }
      }
    }
    if (!files.isEmpty()) {
      parse(files);
    }
  }

  List<RuleTest> tests() {
    return List.copyOf(tests);
  }

  /** How many tests name no rule. */
  int untagged() {
    return untagged;
  }

  /** By the names of docs/07-test-strategy.md; null for files without tests. */
  private static Level levelOf(Path file) {
    String name = file.getFileName().toString();
    if (name.endsWith("Test.java")) {
      return Level.UNIT;
    }
    if (name.endsWith("IT.java")) {
      return Level.INTEGRATION;
    }
    return name.endsWith("E2E.java") ? Level.END_TO_END : null;
  }

  private void parse(List<Path> files) {
    var compiler = ToolProvider.getSystemJavaCompiler();
    if (compiler == null) {
      throw new IllegalStateException("The test analyst needs a JDK, not only a JRE");
    }
    try (StandardJavaFileManager manager =
        compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
      JavacTask task =
          (JavacTask)
              compiler.getTask(
                  null,
                  manager,
                  problem -> {},
                  List.of("-proc:none"),
                  null,
                  manager.getJavaFileObjectsFromPaths(files));
      for (CompilationUnitTree unit : task.parse()) {
        new Finder(levelOf(Path.of(unit.getSourceFile().toUri()))).scan(unit, Set.of());
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Hands the rules of a class down to its tests. */
  private final class Finder extends TreeScanner<Void, Set<String>> {

    private final Level level;
    private String className;

    Finder(Level level) {
      this.level = level;
    }

    @Override
    public Void visitClass(ClassTree node, Set<String> inherited) {
      String outer = className;
      className = node.getSimpleName().toString();
      super.visitClass(node, rules(node.getModifiers(), inherited));
      className = outer;
      return null;
    }

    @Override
    public Void visitMethod(MethodTree node, Set<String> inherited) {
      if (node.getModifiers().getAnnotations().stream()
          .noneMatch(annotation -> TEST_ANNOTATIONS.contains(nameOf(annotation)))) {
        return null;
      }
      Set<String> rules = rules(node.getModifiers(), inherited);
      if (rules.isEmpty()) {
        untagged++;
      }
      // With the annotations: a parameterized test has its error codes there.
      boolean refused = refusal.matcher(node.toString()).find();
      String name = className + "." + node.getName();
      rules.forEach(rule -> tests.add(new RuleTest(rule, level, refused, name)));
      return null;
    }

    private static Set<String> rules(ModifiersTree modifiers, Set<String> inherited) {
      Set<String> rules = new TreeSet<>(inherited);
      for (AnnotationTree annotation : modifiers.getAnnotations()) {
        if (Set.of("Tag", "Tags").contains(nameOf(annotation))) {
          Matcher named = RULE.matcher(annotation.toString());
          while (named.find()) {
            rules.add(named.group(1));
          }
        }
      }
      return rules;
    }

    private static String nameOf(AnnotationTree annotation) {
      String name = annotation.getAnnotationType().toString();
      return name.substring(name.lastIndexOf('.') + 1);
    }
  }
}
