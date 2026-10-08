package com.aa.nxop.bixconverter;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConverterOptionsTest {

  @Test
  void defaultsHaveSafeLimits() {
    var o = ConverterOptions.defaults();
    assertEquals(1_000_000, o.maxInputChars());
    assertEquals(20, o.maxSchemaFindings());
    assertTrue(o.allowedConfigRoots().isEmpty());
  }

  @Test
  void withersReturnModifiedCopies() {
    var clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
    var o = ConverterOptions.defaults().withClock(clock).withAllowedConfigRoots(List.of(Path.of("/x")));
    assertSame(clock, o.clock());
    assertEquals(List.of(Path.of("/x")), o.allowedConfigRoots());
    assertEquals(1_000_000, o.maxInputChars());
  }

  @Test
  void rootsAreDefensivelyCopied() {
    var roots = new ArrayList<Path>();
    var o = ConverterOptions.defaults().withAllowedConfigRoots(roots);
    roots.add(Path.of("/y"));
    assertTrue(o.allowedConfigRoots().isEmpty());
    assertThrows(UnsupportedOperationException.class, () -> o.allowedConfigRoots().add(Path.of("/z")));
  }
}
