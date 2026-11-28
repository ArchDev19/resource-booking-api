package dev.portfolio.resourcebooking;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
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
              "..resourcebooking.booking..");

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
   * domain type they may name is {@link MemberRole}, which is part of that port's signature.
   */
  @ArchTest
  static final ArchRule organizationInternalsAreNotUsedByOtherModules =
      noClasses()
          .that()
          .resideOutsideOfPackage("..resourcebooking.organization..")
          .should()
          .dependOnClassesThat(
              resideInAnyPackage("..organization.api..", "..organization.domain..")
                  .and(not(equivalentTo(MemberRole.class))));

  @ArchTest
  static final ArchRule resourceInternalsAreNotUsedByOtherModules =
      noClasses()
          .that()
          .resideOutsideOfPackage("..resourcebooking.resource..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..resource.api..", "..resource.domain..");
}
