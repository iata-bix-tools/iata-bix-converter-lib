package com.aa.nxop.bixconverter.mapping;

/** Test-only access to package-private Node construction. */
public final class TestNodes {

  private TestNodes() {}

  public static Node array() {
    return new Node(true);
  }

  public static Node scalar(Object value) {
    Node n = Node.object();
    n.setScalar(value);
    return n;
  }
}
