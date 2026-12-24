package com.cloudops.backend.enums;

public enum RemediationStatus {
    /** Proposed by the system; nothing has been done. */
    DRY_RUN,
    /** Approved by a person; may be executed. */
    APPROVED,
    /** Rejected by a person; will never be executed. */
    REJECTED
}