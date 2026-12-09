package com.lcsalvess.dovaryn.unit.util.actor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.lcsalvess.dovaryn.util.actor.ActorIds;
import com.lcsalvess.dovaryn.util.actor.SystemActor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ActorIdsTests {

  @Test
  @DisplayName("forUser should prefix a positive user ID")
  void forUserShouldPrefixPositiveUserId() {
    // Asserts the literal on purpose so a prefix change fails this test.
    assertEquals("user:47", ActorIds.forUser(47L));
  }

  @Test
  @DisplayName("forUser should accept the maximum Long value")
  void forUserShouldAcceptMaxLong() {
    assertEquals("user:" + Long.MAX_VALUE, ActorIds.forUser(Long.MAX_VALUE));
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(longs = {0L, -1L, Long.MIN_VALUE})
  @DisplayName("forUser should reject null and non-positive user IDs")
  void forUserShouldRejectInvalidUserIds(Long userId) {
    assertThrows(IllegalArgumentException.class, () -> ActorIds.forUser(userId));
  }

  @Test
  @DisplayName("forSystem should return the persisted system actor value")
  void forSystemShouldReturnSystemActorValue() {
    // Pins the literal on purpose: changing it would split existing audit records.
    assertEquals("SYSTEM", ActorIds.forSystem());
    assertEquals(SystemActor.NAME, ActorIds.forSystem());
  }
}
