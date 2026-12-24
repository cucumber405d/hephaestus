package de.ibikus.appa.hephaestus.modernjava.patterns.visitor;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.patterns.visitor.WorkStep.Engraving;
import de.ibikus.appa.hephaestus.modernjava.patterns.visitor.WorkStep.Forging;
import de.ibikus.appa.hephaestus.modernjava.patterns.visitor.WorkStep.Quenching;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkStepTest {

    private static final Path SOURCES =
            Path.of("src/main/java", WorkStep.class.getPackageName().replace('.', '/'));

    @Test
    void theVisitorAndTheSwitchGiveTheSameResult() {
        List<WorkStep> steps = List.of(new Forging(3), new Quenching("oil"), new Engraving("No. 7"));

        assertThat(steps).extracting(step -> step.accept(new MinutesVisitor())).containsExactly(60, 15, 10);
        assertThat(steps).extracting(WorkPlan::minutes).containsExactly(60, 15, 10);
    }

    @Test
    void theSourcesCompileAsTheyAre(@TempDir Path classes) throws IOException {
        assertThat(compile(classes, Files.readString(SOURCES.resolve("WorkStep.java"))))
                .isEmpty();
    }

    /** Compiles the real sources with a fourth step added: both ways force every operation to say what it does. */
    @Test
    void aNewStepBreaksTheCompilationOfBoth(@TempDir Path classes) throws IOException {
        var withPolishing =
                Files.readString(SOURCES.resolve("WorkStep.java")).replace("    interface Visitor<R> {", """
                            record Polishing() implements WorkStep {
                                @Override
                                public <R> R accept(Visitor<R> visitor) {
                                    return visitor.visit(this);
                                }
                            }

                            interface Visitor<R> {
                                R visit(Polishing step);
                        """);

        assertThat(compile(classes, withPolishing))
                .containsExactlyInAnyOrder(
                        "MinutesVisitor.java: compiler.err.does.not.override.abstract",
                        "WorkPlan.java: compiler.err.not.exhaustive");
    }

    private static List<String> compile(Path classes, String workStep) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        var problems = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(problems, null, null)) {
            var units = List.of(
                    source("WorkStep.java", workStep),
                    source("MinutesVisitor.java", Files.readString(SOURCES.resolve("MinutesVisitor.java"))),
                    source("WorkPlan.java", Files.readString(SOURCES.resolve("WorkPlan.java"))));
            // should-stop: without it javac skips the exhaustiveness check once another class has an error
            compiler.getTask(
                            null,
                            files,
                            problems,
                            List.of("-proc:none", "-XDshould-stop.ifError=FLOW", "-d", classes.toString()),
                            null,
                            units)
                    .call();
        }
        return problems.getDiagnostics().stream()
                .filter(problem -> problem.getKind() == Diagnostic.Kind.ERROR)
                // newer compilers also name the missing case, under a code of its own: "not.exhaustive.details"
                .map(problem -> problem.getSource().getName().substring(1) + ": "
                        + problem.getCode().replaceFirst("\\.details$", ""))
                .toList();
    }

    private static JavaFileObject source(String name, String text) {
        return new SimpleJavaFileObject(URI.create("string:///" + name), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return text;
            }
        };
    }
}
