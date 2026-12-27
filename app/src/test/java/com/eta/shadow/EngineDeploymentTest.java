package com.eta.shadow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;

import static org.junit.Assert.*;

public class EngineDeploymentTest {
    @Test public void onlyANewInstallStepExtendsTheDeadline() {
        ArrayList<String> samples = new ArrayList<>();
        EngineDeployment progress = new EngineDeployment(0, samples::add);
        assertEquals("AUTH_TIMEOUT", progress.timeout());
        progress.accept("ETA_ENGINE_PHASE=PREPARE", 1000);
        progress.accept("ETA_ENGINE_PHASE=VERIFY", 2000);
        progress.accept("ETA_ENGINE_PHASE=VERIFY", 6000);
        progress.accept("ETA_ENGINE_PHASE=OTHER", 6000);
        progress.accept("ETA_ENGINE_PHASE=AUTH", 6000);
        assertEquals(0, progress.remaining(12_000));
        assertEquals("VERIFY_TIMEOUT", progress.timeout());
        progress.accept("ETA_ENGINE_DURATION=VERIFY_57ms", 6010);
        progress.accept("ETA_ENGINE_DURATION=VERIFY_57ms_private", 6010);
        progress.accept("ETA_ENGINE_DURATION=STOP_57ms", 6010);
        assertEquals(Collections.singletonList("VERIFY_57ms"), samples);
        for (String phase : new String[]{"STOP", "REPLACE", "START", "HANDSHAKE", "ROLLBACK", "RESTORE"}) {
            progress.accept("ETA_ENGINE_PHASE=" + phase, 7000);
            assertEquals(phase + "_TIMEOUT", progress.timeout());
            assertEquals(phase + "_TIMEOUT", Engine.deploymentFailure("ETA_ENGINE_ERROR=" + phase + "_TIMEOUT", null));
        }
        assertNull(progress.result(0));
        assertEquals("INSTALL_INTERRUPTED", progress.result(137));
        progress.accept("ETA_ENGINE_ERROR=PORT_BUSY", 8000);
        progress.accept("ETA_ENGINE_ERROR=ROLLBACK_FAILED", 8001);
        assertEquals("PORT_BUSY", progress.result(7));
    }

    @Test public void bootRecoveryNeverRetriesRefusalOrRequestsANewGrant() {
        EngineDeployment progress = new EngineDeployment(0, unused -> {});
        progress.accept("su: cannot connect to daemon", 50);
        String unavailable = progress.result(1);
        assertEquals("ROOT_MANAGER_UNAVAILABLE", unavailable);
        assertEquals(0, EngineDeployment.bootRetry(unavailable, false, 1000, 0));
        assertEquals(2000, EngineDeployment.bootRetry(unavailable, true, 1000, 0));
        assertEquals(4000, EngineDeployment.bootRetry(unavailable, true, 3000, 1));
        assertEquals(30000, EngineDeployment.bootRetry(unavailable, true, 5000, 8));
        assertEquals(0, EngineDeployment.bootRetry(unavailable, true, 179_000, 8));
        progress.accept("su: permission denied", 100);
        assertEquals("ROOT_DENIED", progress.result(1));
        assertEquals(0, EngineDeployment.bootRetry(progress.result(1), true, 1000, 0));
        assertEquals("NO_SU", EngineDeployment.spawnFailure("error=2, No such file or directory"));
        assertEquals("SU_IO_FAILED", EngineDeployment.spawnFailure("unknown"));
        assertEquals(0, EngineDeployment.bootRetry("NO_SU", false, 500, 0));
        assertEquals(0, EngineDeployment.bootRetry("NO_SU", true, 181_000, 0));
        assertEquals(0, EngineDeployment.bootRetry("AUTH_TIMEOUT", true, 500, 0));
    }
}
