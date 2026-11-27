package dev.aponder.schemfoundry.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aponder.schemfoundry.api.model.DeploymentState;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.economy.Charge;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DeploymentJournalTest {
    @TempDir
    Path dir;

    static DeploymentRecord record() {
        DeploymentRecord r = new DeploymentRecord();
        r.id = UUID.randomUUID().toString();
        r.playerId = UUID.randomUUID().toString();
        r.playerName = "Alex";
        r.blueprintId = "lab";
        r.token = UUID.randomUUID().toString();
        r.worldId = UUID.randomUUID().toString();
        r.worldName = "world";
        r.rotation = Rotation.CLOCKWISE_90;
        r.mode = PlacementMode.CUSTOM_Y;
        r.bounds = new int[] {0, -48, 0, 10, -40, 12};
        r.charge = new Charge(5.0, 2, Map.of("IRON_INGOT", 3));
        return r;
    }

    @Test
    void transitionsArePersistedAndReloaded() throws Exception {
        DeploymentJournal j = new DeploymentJournal(dir, Logger.getLogger("t"));
        j.load();
        DeploymentRecord r = record();
        j.create(r);
        j.transition(r, DeploymentState.RESERVING, "reserved");
        j.transition(r, DeploymentState.EXCAVATING, "dig");
        DeploymentJournal reloaded = new DeploymentJournal(dir, Logger.getLogger("t"));
        reloaded.load();
        DeploymentRecord back = reloaded.get(r.uuid()).orElseThrow();
        assertEquals(DeploymentState.EXCAVATING, back.state);
        assertEquals(3, back.transitions.size());
        assertEquals(Rotation.CLOCKWISE_90, back.rotation);
        assertEquals(5.0, back.charge.money());
        assertEquals(3, back.charge.items().get("IRON_INGOT"));
        assertTrue(back.state.mayHaveModifiedWorld());
    }

    @Test
    void findsByUniquePrefixAndSortsHistory() throws Exception {
        DeploymentJournal j = new DeploymentJournal(dir, Logger.getLogger("t"));
        j.load();
        DeploymentRecord a = record();
        j.create(a);
        Thread.sleep(5);
        DeploymentRecord b = record();
        j.create(b);
        assertEquals(a.id, j.find(a.id.substring(0, 8)).orElseThrow().id);
        assertEquals(b.id, j.history(10).get(0).id().toString());
        assertEquals(2, j.activeCount());
    }

    @Test
    void malformedRecordsAreSkipped() throws Exception {
        Files.writeString(dir.resolve("junk.json"), "{]");
        Files.writeString(dir.resolve("partial.json"), "{\"id\":\"" + UUID.randomUUID() + "\"}");
        DeploymentJournal j = new DeploymentJournal(dir, Logger.getLogger("t"));
        j.load();
        assertEquals(0, j.all().size());
    }

    @Test
    void terminalStatesAreClassified() {
        assertTrue(DeploymentState.COMPLETED.isTerminal());
        assertTrue(DeploymentState.RECOVERY_REQUIRED.isTerminal());
        assertTrue(!DeploymentState.PASTING.isTerminal());
        assertTrue(!DeploymentState.SNAPSHOTTING.mayHaveModifiedWorld());
    }
}
