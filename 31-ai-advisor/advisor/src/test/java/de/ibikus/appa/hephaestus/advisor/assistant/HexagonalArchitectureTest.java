package de.ibikus.appa.hephaestus.advisor.assistant;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

/** Hexagonal architecture rules. */
class HexagonalArchitectureTest {

    private static final String BASE = AssistantApplication.class.getPackageName();

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(BASE);

    @Test
    void layersDependInward() {
        layeredArchitecture()
                .consideringOnlyDependenciesInLayers()
                .optionalLayer("Domain")
                .definedBy(BASE + ".domain..")
                .optionalLayer("Application")
                .definedBy(BASE + ".application..")
                .optionalLayer("AdapterIn")
                .definedBy(BASE + ".adapter.in..")
                .optionalLayer("AdapterOut")
                .definedBy(BASE + ".adapter.out..")
                .whereLayer("AdapterIn")
                .mayNotBeAccessedByAnyLayer()
                .whereLayer("AdapterOut")
                .mayNotBeAccessedByAnyLayer()
                .whereLayer("Application")
                .mayOnlyBeAccessedByLayers("AdapterIn", "AdapterOut")
                .whereLayer("Domain")
                .mayOnlyBeAccessedByLayers("Application", "AdapterIn", "AdapterOut")
                .check(classes);
    }

    @Test
    void domainDependsOnlyOnJdk() {
        classes()
                .that()
                .resideInAPackage(BASE + ".domain..")
                .should()
                .onlyDependOnClassesThat()
                // JSpecify: nullness annotations only (no behaviour), checked by NullAway (22-quality-gates)
                .resideInAnyPackage(BASE + ".domain..", "java..", "org.jspecify.annotations..")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** The framework of the model stays at the edge: the checks of an answer must not depend on it. */
    @Test
    void springAiOnlyInAdapters() {
        noClasses()
                .that()
                .resideOutsideOfPackage(BASE + ".adapter..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("org.springframework.ai..", "io.modelcontextprotocol..")
                .check(classes);
    }
}
