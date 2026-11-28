package dev.portfolio.resourcebooking.organization.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MemberRoleTest {

  @ParameterizedTest(name = "{0} includes {1}: {2}")
  @CsvSource({
    "ADMIN,   ADMIN,   true",
    "ADMIN,   MANAGER, true",
    "ADMIN,   MEMBER,  true",
    "MANAGER, ADMIN,   false",
    "MANAGER, MANAGER, true",
    "MANAGER, MEMBER,  true",
    "MEMBER,  ADMIN,   false",
    "MEMBER,  MANAGER, false",
    "MEMBER,  MEMBER,  true"
  })
  void rolesAreHierarchical(MemberRole held, MemberRole required, boolean expected) {
    assertThat(held.includes(required)).isEqualTo(expected);
  }
}
