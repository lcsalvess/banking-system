package com.lcsalvess.bankingsystem.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.lcsalvess.bankingsystem.BankingSystemApplication;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Enforces architectural boundaries between application packages.
 */
@SuppressWarnings("unused")
@AnalyzeClasses(
    packagesOf = BankingSystemApplication.class,
    importOptions = ImportOption.DoNotIncludeTests.class
)
public class BankingSystemArchitectureTests {

  @ArchTest
  public static final ArchRule CONTROLLERS_MUST_NOT_ACCESS_REPOSITORIES =
      noClasses()
          .that().resideInAPackage("..controller..")
          .should().dependOnClassesThat()
          .resideInAPackage("..repository..");

  @ArchTest
  public static final ArchRule SERVICES_MUST_NOT_DEPEND_ON_CONTROLLERS =
      noClasses()
          .that().resideInAPackage("..service..")
          .should().dependOnClassesThat()
          .resideInAPackage("..controller..");

  @ArchTest
  public static final ArchRule REPOSITORIES_MUST_NOT_DEPEND_ON_SERVICES =
      noClasses()
          .that().resideInAPackage("..repository..")
          .should().dependOnClassesThat()
          .resideInAPackage("..service..");

  @ArchTest
  public static final ArchRule ENTITIES_MUST_NOT_DEPEND_ON_APPLICATION_LAYERS =
      noClasses()
          .that().resideInAPackage("..entity..")
          .should().dependOnClassesThat()
          .resideInAnyPackage(
              "..controller..",
              "..service..",
              "..repository..",
              "..dto.."
          );

  @ArchTest
  public static final ArchRule PACKAGES_MUST_BE_FREE_OF_CYCLES =
      slices()
          .matching("com.lcsalvess.bankingsystem.(*)..")
          .should()
          .beFreeOfCycles();

  @ArchTest
  public static final ArchRule SERVICES_MUST_NOT_DEPEND_ON_WEB =
      noClasses()
          .that().resideInAPackage("..service..")
          .should().dependOnClassesThat()
          .resideInAPackage("..web..");

  @ArchTest
  public static final ArchRule SERVICES_MUST_NOT_DEPEND_ON_EXTERNAL_INTEGRATIONS =
      noClasses()
          .that().resideInAPackage("..service..")
          .should().dependOnClassesThat()
          .resideInAPackage("..external..");
}
