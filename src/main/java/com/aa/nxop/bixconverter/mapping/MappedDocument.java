package com.aa.nxop.bixconverter.mapping;

import com.aa.nxop.bixconverter.model.Issue;
import java.util.List;

public record MappedDocument(Node root, List<Issue> warnings, int mappedFieldCount) {}
