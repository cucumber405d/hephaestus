package de.ibikus.appa.hephaestus.wf.ordering;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

/**
 * Hexagonal like the participants, plus a workflow layer: the workflow is Temporal code and must stay deterministic,
 * so it may not touch Spring, JDBC, the wall clock, randomness or threads.
 */
class OrderingArchitectureTest {

    private static final String BASE = OrderingApplication.class.getPackageName();

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(BASE);

    @Test
    void layersDependInward() {
        layeredArchitecture()
                .consideringOnlyDependenciesInLayers()
                .layer("Domain")
                .definedBy(BASE + ".domain..")
                .layer("Application")
                .definedBy(BASE + ".application..")
                .layer("Workflow")
                .definedBy(BASE + ".workflow..")
                .layer("AdapterIn")
                .definedBy(BASE + ".adapter.in..")
                .layer("AdapterOut")
                .definedBy(BASE + ".adapter.out..")
                .whereLayer("AdapterIn")
                .mayNotBeAccessedByAnyLayer()
                .whereLayer("AdapterOut")
                .mayNotBeAccessedByAnyLayer()
                .whereLayer("Workflow")
                .mayOnlyBeAccessedByLayers("AdapterIn", "AdapterOut")
                .whereLayer("Application")
                .mayOnlyBeAccessedByLayers("AdapterIn", "AdapterOut")
                .whereLayer("Domain")
                .mayOnlyBeAccessedByLayers("Application", "AdapterIn", "AdapterOut")
                .check(classes);
    }

    @Test
    void temporalNotInTheCore() {
        noClasses()
                .that()
                .resideInAnyPackage(BASE + ".domain..", BASE + ".application..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("io.temporal..")
                .check(classes);
    }

    @Test
    void workflowIsDeterministic() {
        noClasses()
                .that()
                .resideInAPackage(BASE + ".workflow..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("org.springframework..", "java.sql..", "javax.sql..")
                .orShould()
                .dependOnClassesThat()
                .haveFullyQualifiedName("java.time.Clock")
                .orShould()
                .dependOnClassesThat()
                .haveFullyQualifiedName("java.util.Random")
                .orShould()
                .dependOnClassesThat()
                .haveFullyQualifiedName("java.lang.Thread")
                .orShould()
                .callMethod(java.time.Instant.class, "now")
                .orShould()
                .callMethod(System.class, "currentTimeMillis")
                .orShould()
                .callMethod(java.util.UUID.class, "randomUUID")
                .check(classes);
    }

    @Test
    void domainIsPlainJava() {
        noClasses()
                .that()
                .resideInAPackage(BASE + ".domain..")
                .should()
                .dependOnClassesThat()
                .resideOutsideOfPackages(BASE + ".domain..", "java..")
                .check(classes);
    }
}
