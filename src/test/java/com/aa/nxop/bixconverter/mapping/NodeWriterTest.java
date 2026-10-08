package com.aa.nxop.bixconverter.mapping;

import static org.junit.jupiter.api.Assertions.*;

import com.aa.nxop.bixconverter.config.TargetPath;
import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.IssueCode;
import org.junit.jupiter.api.Test;

class NodeWriterTest {

  final Node root = Node.object();
  final NodeWriter w = new NodeWriter(root);

  void assertCollision(String path, Object v) {
    var e = assertThrows(ConversionException.class, () -> w.write(TargetPath.parse(path), v));
    assertEquals(IssueCode.MAP_TARGET_COLLISION, e.issues().get(0).code());
  }

  @Test
  void writesNestedScalar() {
    w.write(TargetPath.parse("a/b"), "x");
    assertEquals("x", root.fields().get("a").fields().get("b").scalar());
  }

  @Test
  void attributesAreStoredOnTargetNode() {
    w.write(TargetPath.parse("a/@id"), "7");
    assertEquals("7", root.fields().get("a").attributes().get("id"));
    assertCollision("a/@id", "8");
  }

  @Test
  void arrayItemsAreSharedWithinOccurrenceAndFreshAcrossOccurrences() {
    w.beginOccurrence();
    w.write(TargetPath.parse("x[]/a"), "1");
    w.write(TargetPath.parse("x[]/b"), "2");
    w.beginOccurrence();
    w.write(TargetPath.parse("x[]/a"), "3");
    var items = root.fields().get("x").items();
    assertEquals(2, items.size());
    assertEquals(2, items.get(0).fields().size());
  }

  @Test
  void rejectsScalarObjectCollisions() {
    w.write(TargetPath.parse("a"), "x");
    assertCollision("a", "y");
    assertCollision("a/b", "y");
    w.write(TargetPath.parse("o/c"), "x");
    assertCollision("o", "y");
  }

  @Test
  void rejectsArrayScalarCollisions() {
    w.write(TargetPath.parse("a"), "x");
    assertCollision("a[]", "y");
    w.write(TargetPath.parse("s[]"), "1");
    assertCollision("s", "2");
    assertCollision("s[]/k", "2");
    w.write(TargetPath.parse("o[]/k"), "1");
    assertCollision("o[]", "2");
  }

  @Test
  void rejectsDescendingThroughScalar() {
    w.write(TargetPath.parse("a/b"), "x");
    assertCollision("a/b/c", "y");
  }

  @Test
  void arrayItemWithAttribute() {
    w.beginOccurrence();
    w.write(TargetPath.parse("x[]/@k"), "v");
    assertEquals("v", root.fields().get("x").items().get(0).attributes().get("k"));
  }
}
