-- Records the human decision on a proposed remediation (approve or reject).

ALTER TABLE remediation_actions
    ADD COLUMN decided_at    TIMESTAMPTZ,
    ADD COLUMN decided_by    VARCHAR(64),
    ADD COLUMN decision_note TEXT;