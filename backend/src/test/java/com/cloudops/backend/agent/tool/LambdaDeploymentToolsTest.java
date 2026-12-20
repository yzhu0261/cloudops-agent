package com.cloudops.backend.agent.tool;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LambdaDeploymentToolsTest {

    @Test
    void previousIsTheHighestVersionBelowCurrent() {
        assertEquals("2", LambdaDeploymentTools.previousVersion("3", List.of("3", "2", "1")));
    }

    @Test
    void firstVersionHasNoPrevious() {
        assertNull(LambdaDeploymentTools.previousVersion("1", List.of("1")));
    }

    @Test
    void skipsDeletedVersions() {
        // version 4 was deleted
        assertEquals("3", LambdaDeploymentTools.previousVersion("5", List.of("5", "3", "1")));
    }

    @Test
    void afterARollbackThePreviousIsStillOlderThanTheAlias() {
        // alias already rolled back to 2 while 3 still exists
        assertEquals("1", LambdaDeploymentTools.previousVersion("2", List.of("3", "2", "1")));
    }

    @Test
    void nonNumericAliasVersionHasNoPrevious() {
        assertNull(LambdaDeploymentTools.previousVersion("$LATEST", List.of("2", "1")));
    }
}