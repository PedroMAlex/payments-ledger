package io.github.pedromalex.ledger.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Set;

/**
 * The seven architecture rules of ADR-0005, built for a root package so that the same rules run
 * against the production code and against the fixtures that prove each rule can fail.
 *
 * <p>Rules that look at a single layer allow an empty layer: while the skeleton has no classes in
 * {@code domain} or {@code application}, there is nothing to check yet, and {@link ArchitectureRulesTest}
 * is what proves these rules are not vacuous.
 */
final class ArchitectureRules {

    private static final String[] PERSISTENCE_APIS = {"jakarta.persistence..", "org.springframework.jdbc..", "java.sql.."};

    private static final Set<String> FLOATING_POINT_TYPES =
            Set.of("double", "float", Double.class.getName(), Float.class.getName());

    private ArchitectureRules() {
    }

    /** Rule 1: {@code domain} depends on nothing outside the JDK. */
    static ArchRule domainDependsOnlyOnTheJdk(String root) {
        return classes().that().resideInAPackage(root + ".domain..")
                .should().onlyDependOnClassesThat().resideInAnyPackage(root + ".domain..", "java..")
                .because("the domain must stay free of Spring, JPA and JDBC (ADR-0005, rule 1)")
                .allowEmptyShould(true);
    }

    /** Rule 2: {@code application} depends only on {@code domain}. */
    static ArchRule applicationDependsOnlyOnDomain(String root) {
        return classes().that().resideInAPackage(root + ".application..")
                .should().onlyDependOnClassesThat()
                .resideInAnyPackage(root + ".application..", root + ".domain..", "java..")
                .because("use cases see only the domain; transactions come from config (ADR-0005, rule 2)")
                .allowEmptyShould(true);
    }

    /** Rule 3: adapters may depend on {@code application} and {@code domain}, never the reverse. */
    static ArchRule adaptersAreNeverDependedOnByInnerLayers(String root) {
        return noClasses().that().resideInAnyPackage(root + ".domain..", root + ".application..")
                .should().dependOnClassesThat().resideInAPackage(root + ".adapters..")
                .because("dependencies point inwards (ADR-0005, rule 3)")
                .allowEmptyShould(true);
    }

    /** Rule 4: adapters do not depend on each other. */
    static ArchRule adaptersDoNotDependOnEachOther(String root) {
        return slices().matching(root + ".adapters.(*).(*)..")
                .should().notDependOnEachOther()
                .because("each adapter talks to the core, not to another adapter (ADR-0005, rule 4)")
                .allowEmptyShould(true);
    }

    /** Rule 5: no cycles between packages. */
    static ArchRule packagesAreFreeOfCycles(String root) {
        return slices().matching(root + ".(**)")
                .should().beFreeOfCycles()
                .because("cycles make layers impossible to reason about (ADR-0005, rule 5)")
                .allowEmptyShould(true);
    }

    /** Rule 6: only the persistence adapter may use JPA, JDBC or SQL. */
    static ArchRule onlyPersistenceAdapterUsesJpaOrJdbc(String root) {
        return noClasses().that().resideOutsideOfPackage(root + ".adapters.out.persistence..")
                .should().dependOnClassesThat().resideInAnyPackage(PERSISTENCE_APIS)
                .because("SQL, locks and transactions on tables live in one adapter (ADR-0005, rule 6)")
                .allowEmptyShould(true);
    }

    /** Rule 7: {@code domain} and {@code application} never declare floating-point fields, parameters or returns. */
    static ArchRule coreNeverUsesFloatingPoint(String root) {
        return classes().that().resideInAnyPackage(root + ".domain..", root + ".application..")
                .should(declareNoFloatingPointTypes())
                .because("money is a long in minor units, never double or float (ADR-0005, rule 7; ADR-0002)")
                .allowEmptyShould(true);
    }

    private static ArchCondition<JavaClass> declareNoFloatingPointTypes() {
        return new ArchCondition<>("declare no double, float, Double or Float fields, parameters or return types") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                for (JavaField field : javaClass.getFields()) {
                    if (isFloatingPoint(field.getRawType())) {
                        events.add(SimpleConditionEvent.violated(field,
                                field.getFullName() + " has floating-point type " + field.getRawType().getName()));
                    }
                }
                for (JavaCodeUnit codeUnit : javaClass.getCodeUnits()) {
                    if (isFloatingPoint(codeUnit.getRawReturnType())) {
                        events.add(SimpleConditionEvent.violated(codeUnit,
                                codeUnit.getFullName() + " returns floating-point type "
                                        + codeUnit.getRawReturnType().getName()));
                    }
                    for (JavaClass parameterType : codeUnit.getRawParameterTypes()) {
                        if (isFloatingPoint(parameterType)) {
                            events.add(SimpleConditionEvent.violated(codeUnit,
                                    codeUnit.getFullName() + " takes floating-point parameter "
                                            + parameterType.getName()));
                        }
                    }
                }
            }
        };
    }

    private static boolean isFloatingPoint(JavaClass type) {
        return FLOATING_POINT_TYPES.contains(type.getName());
    }
}
