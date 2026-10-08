package com.aa.nxop.bixconverter.config;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class TargetPathTest {

  @Test
  void parsesStepsArraysAndAttribute() {
    var p = TargetPath.parse("a/b[]/c/@id");
    assertEquals(3, p.steps().size());
    assertFalse(p.steps().get(0).array());
    assertTrue(p.steps().get(1).array());
    assertEquals("b", p.steps().get(1).name());
    assertEquals("id", p.attribute());
    assertEquals("a/b[]/c/@id", p.text());
  }

  @Test
  void pathWithoutAttribute() {
    assertNull(TargetPath.parse("a").attribute());
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", " ", "/a", "a/", "a//b", "1a", "a b", "@id", "a/@id/b", "a/@1x", "[]", "a/@"})
  void rejectsInvalidPaths(String path) {
    assertThrows(IllegalArgumentException.class, () -> TargetPath.parse(path));
  }
}
