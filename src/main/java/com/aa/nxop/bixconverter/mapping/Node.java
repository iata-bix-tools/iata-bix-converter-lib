package com.aa.nxop.bixconverter.mapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Target-neutral document node: object (fields), array (items) or scalar with attributes. */
public final class Node {

  private final boolean array;
  private final Map<String, Node> fields = new LinkedHashMap<>();
  private final List<Node> items = new ArrayList<>();
  private final Map<String, Object> attributes = new TreeMap<>();
  private Object scalar;

  Node(boolean array) {
    this.array = array;
  }

  public static Node object() {
    return new Node(false);
  }

  public boolean isArray() {
    return array;
  }

  public Map<String, Node> fields() {
    return fields;
  }

  public List<Node> items() {
    return items;
  }

  public Map<String, Object> attributes() {
    return attributes;
  }

  public Object scalar() {
    return scalar;
  }

  void setScalar(Object value) {
    this.scalar = value;
  }

  boolean hasScalar() {
    return scalar != null;
  }

  boolean hasStructure() {
    return !fields.isEmpty() || !items.isEmpty();
  }
}
