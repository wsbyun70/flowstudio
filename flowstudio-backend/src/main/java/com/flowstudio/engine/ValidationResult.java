package com.flowstudio.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ValidationResult {

    private final List<ValidationIssue> issues;

    public ValidationResult(List<ValidationIssue> issues) {
        this.issues = issues == null
                ? Collections.<ValidationIssue>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(issues));
    }

    public List<ValidationIssue> getIssues() {
        return issues;
    }

    public boolean isValid() {
        for (ValidationIssue i : issues) {
            if (i.getLevel() == ValidationIssue.Level.ERROR) return false;
        }
        return true;
    }

    public int getErrorCount() {
        int n = 0;
        for (ValidationIssue i : issues) {
            if (i.getLevel() == ValidationIssue.Level.ERROR) n++;
        }
        return n;
    }

    public int getWarningCount() {
        int n = 0;
        for (ValidationIssue i : issues) {
            if (i.getLevel() == ValidationIssue.Level.WARNING) n++;
        }
        return n;
    }
}
