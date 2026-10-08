package org.iata.baggage.mapping;

import org.iata.baggage.model.Issue;
import java.util.List;

public record MappedDocument(Node root, List<Issue> warnings, int mappedFieldCount) {}
