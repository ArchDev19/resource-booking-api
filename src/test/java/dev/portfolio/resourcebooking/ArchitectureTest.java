package dev.portfolio.resourcebooking;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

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
}
