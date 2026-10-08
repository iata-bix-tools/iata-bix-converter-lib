package com.aa.nxop.bixconverter.mapping;

import com.aa.nxop.bixconverter.model.IssueCode;

final class FieldException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final transient IssueCode code;

  FieldException(IssueCode code, String message) {
    super(message, null, false, false);
    this.code = code;
  }

  IssueCode code() {
    return code;
  }
}
