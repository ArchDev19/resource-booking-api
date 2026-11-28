package dev.portfolio.resourcebooking;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import dev.portfolio.resourcebooking.organization.domain.BookingPolicy;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;

/**
 * Executable architecture rules (ADR-0001). A violation fails the build, so module boundaries do
 * not erode silently over time.
 */
@AnalyzeClasses(
    packages = "dev.portfolio.resourcebooking",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  @ArchTest
  static final ArchRule sharedKernelDoesNotDependOnFeatureModules =
      noClasses()
          .that()
          .resideInAPackage("..resourcebooking.shared..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "..resourcebooking.identity..",
              "..resourcebooking.organization..",
              "..resourcebooking.resource..",
              "..resourcebooking.booking..",
              "..resourcebooking.audit..");

  @ArchTest
  static final ArchRule domainDoesNotDependOnOuterLayers =
      noClasses()
          .that()
          .resideInAPackage("..domain..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..api..", "..application..", "org.springframework.web..");

  @ArchTest
  static final ArchRule applicationLayerDoesNotDependOnWebLayer =
      noClasses()
          .that()
          .resideInAPackage("..application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..api..", "org.springframework.web..", "jakarta.servlet..");

  @ArchTest
  static final ArchRule controllersDoNotUseRepositoriesDirectly =
      noClasses()
          .that()
          .resideInAPackage("..api..")
          .should()
          .dependOnClassesThat()
          .haveSimpleNameEndingWith("Repository");

  /**
   * ADR-0001: modules talk through each other's {@code application} package only. Reaching into
   * another module's entities, repositories or controllers would couple their internals.
   */
  @ArchTest
  static final ArchRule identityInternalsAreNotUsedByOtherModules =
      noClasses()
          .that()
          .resideOutsideOfPackage("..resourcebooking.identity..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..identity.domain..", "..identity.api..");

  /**
   * Other modules authorize through {@code organization.application.OrganizationAccess}. The only
   * domain types they may name are the published value types {@link MemberRole} and {@link
   * BookingPolicy}.
   */
  @ArchTest
  static final ArchRule organizationInternalsAreNotUsedByOtherModules =
      noClasses()
          .that()
          .resideOutsideOfPackage("..resourcebooking.organization..")
          .should()
          .dependOnClassesThat(
              resideInAnyPackage("..organization.api..", "..organization.domain..")
                  .and(not(equivalentTo(MemberRole.class)))
                  .and(not(equivalentTo(BookingPolicy.class))));

  @ArchTest
  static final ArchRule resourceInternalsAreNotUsedByOtherModules =
      noClasses()
          .that()
          .resideOutsideOfPackage("..resourcebooking.resource..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..resource.api..", "..resource.domain..");

  @ArchTest
  static final ArchRule bookingInternalsAreNotUsedByOtherModules =
      noClasses()
          .that()
          .resideOutsideOfPackage("..resourcebooking.booking..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "..booking.api..", "..booking.domain..", "..booking.infrastructure..");

  /**
   * The booking domain is plain Java (ADR-0001): no Spring, no JPA, no other module. Its only
   * dependency outside the JDK is the shared error base class.
   */
  @ArchTest
  static final ArchRule bookingDomainIsFrameworkFree =
      classes()
          .that()
          .resideInAPackage("..booking.domain..")
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage("java..", "..booking.domain..", "..resourcebooking.shared.error..");

  /** Use cases depend on the persistence port, never on the JPA adapter behind it. */
  @ArchTest
  static final ArchRule bookingApplicationDoesNotDependOnInfrastructure =
      noClasses()
          .that()
          .resideInAPackage("..booking.application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..booking.infrastructure..", "jakarta.persistence..");

  /**
   * Business modules never call the audit module; they publish {@code shared.audit.AuditEvent} and
   * the audit module listens. Removing auditing would not change a single business class.
   */
  @ArchTest
  static final ArchRule businessModulesDoNotDependOnTheAuditModule =
      noClasses()
          .that()
          .resideOutsideOfPackage("..resourcebooking.audit..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..resourcebooking.audit..");
}
