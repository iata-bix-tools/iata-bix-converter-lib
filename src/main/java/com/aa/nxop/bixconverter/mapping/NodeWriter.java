package com.aa.nxop.bixconverter.mapping;

import com.aa.nxop.bixconverter.config.TargetPath;
import com.aa.nxop.bixconverter.model.ConversionException;
import com.aa.nxop.bixconverter.model.Issue;
import com.aa.nxop.bixconverter.model.IssueCode;
import java.util.HashMap;
import java.util.Map;

/** Writes values into a {@link Node} tree; array instances are scoped to one segment occurrence. */
final class NodeWriter {

  private final Node root;
  private final Map<String, Node> occurrenceItems = new HashMap<>();

  NodeWriter(Node root) {
    this.root = root;
  }

  /** Starts a new segment occurrence so repeating nodes get fresh instances. */
  void beginOccurrence() {
    occurrenceItems.clear();
  }

  void write(TargetPath path, Object value) {
    Node current = root;
    StringBuilder prefix = new StringBuilder();
    var steps = path.steps();
    for (int i = 0; i < steps.size(); i++) {
      TargetPath.Step step = steps.get(i);
      prefix.append('/').append(step.name());
      boolean last = i == steps.size() - 1;
      if (!step.array()) {
        current = child(current, step.name(), false, path);
        continue;
      }
      Node array = child(current, step.name(), true, path);
      if (last && path.attribute() == null) {
        appendScalar(array, value, path);
        return;
      }
      String key = prefix.toString();
      Node item = occurrenceItems.get(key);
      if (item == null) {
        if (array.items().stream().anyMatch(Node::hasScalar)) {
          throw collision(path);
        }
        item = Node.object();
        array.items().add(item);
        occurrenceItems.put(key, item);
      }
      current = item;
    }
    assign(current, path, value);
  }

  private static Node child(Node parent, String name, boolean array, TargetPath path) {
    if (parent.isArray() || parent.hasScalar()) {
      throw collision(path);
    }
    Node existing = parent.fields().get(name);
    if (existing == null) {
      existing = new Node(array);
      parent.fields().put(name, existing);
    } else if (existing.isArray() != array) {
      throw collision(path);
    }
    return existing;
  }

  private static void appendScalar(Node array, Object value, TargetPath path) {
    if (array.items().stream().anyMatch(i -> !i.hasScalar())) {
      throw collision(path);
    }
    Node item = Node.object();
    item.setScalar(value);
    array.items().add(item);
  }

  private static void assign(Node target, TargetPath path, Object value) {
    if (path.attribute() != null) {
      if (target.attributes().putIfAbsent(path.attribute(), value) != null) {
        throw collision(path);
      }
      return;
    }
    if (target.hasScalar() || target.hasStructure() || target.isArray()) {
      throw collision(path);
    }
    target.setScalar(value);
  }

  private static ConversionException collision(TargetPath path) {
    return new ConversionException(
        Issue.error(IssueCode.MAP_TARGET_COLLISION, "Incompatible writes to the same target node")
            .at(null, path.text()));
  }
}
